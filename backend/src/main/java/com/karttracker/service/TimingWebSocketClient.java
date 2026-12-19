package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.RaceSessionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Base class for the live timing WebSocket clients.
 * Uses the JDK WebSocket client so the browser's Origin header can be sent.
 * Subclasses turn raw text frames into laps and pit signals; this class does the connection,
 * session filtering, deduplication, persistence, pit-stop bookkeeping, SSE broadcast, recording and replay.
 */
@Slf4j
public abstract class TimingWebSocketClient {

    private static final ScheduledExecutorService KEEP_ALIVE_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "timing-websocket-keepalive");
                thread.setDaemon(true);
                return thread;
            });

    /** The feed says a kart entered (entering = true) or left (false) the pit. */
    public record PitSignal(String kartNumber, boolean entering) { }

    /** What one frame contained. */
    protected record FeedResult(List<Lap> laps, List<PitSignal> pit) {
        static FeedResult laps(List<Lap> laps) {
            return new FeedResult(laps, List.of());
        }
    }

    @Autowired protected LapRepository lapRepository;
    @Autowired protected SseEmitterService sseEmitterService;
    @Autowired protected RaceSessionRepository sessionRepository;
    @Autowired protected PitStopService pitStopService;
    @Autowired protected ObjectMapper objectMapper;

    @Value("${karttracker.timing.record-frames:false}")
    private boolean recordFrames;

    @Value("${karttracker.timing.record-dir:./data/frames}")
    private String recordDir;

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private volatile WebSocket webSocket;
    private volatile ScheduledFuture<?> keepAliveTask;
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean connecting = new AtomicBoolean(false);
    private BufferedWriter recorder;

    // ── Provider-specific ────────────────────────────────────────────────────

    protected abstract Lap.TimingSource getSource();

    /** Fallback URL from application.properties when the session has none. */
    protected abstract String getDefaultWsUrl();

    /** Convert one text frame into completed laps and pit signals. */
    protected abstract FeedResult parseMessage(String message) throws Exception;

    /** Origin header to send on the handshake (null = none). */
    protected String getOrigin() { return null; }

    /** Optional text frame to send right after connecting (null = none). */
    protected String getInitMessage() { return null; }

    /** Optional text frame to send periodically to keep the provider connection alive. */
    protected String getKeepAliveMessage() { return null; }

    /** Called on every new connection and before a replay: reset any parser state. */
    protected void onConnected() { }

    // ── Connection ───────────────────────────────────────────────────────────

    /** Non-blocking. Safe to call repeatedly (the reconnect scheduler does). */
    public void connect(String url) {
        String target = (url == null || url.isBlank()) ? getDefaultWsUrl() : url.trim();
        if (target == null || target.isBlank()) {
            log.error("[{}] No timing URL configured for this session", getSource());
            return;
        }
        if (connected.get() || !connecting.compareAndSet(false, true)) return;

        var builder = httpClient.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10));
        if (getOrigin() != null) builder.header("Origin", getOrigin());

        log.info("[{}] Connecting to {}", getSource(), target);
        builder.buildAsync(URI.create(target), new FeedListener()).whenComplete((ws, ex) -> {
            if (ex != null) {
                connecting.set(false);
                log.error("[{}] Failed to connect to {}: {}", getSource(), target, ex.toString());
            }
        });
    }

    public void disconnect() {
        WebSocket old = webSocket;
        webSocket = null;               // events from the old socket are ignored from now on
        connected.set(false);
        connecting.set(false);
        cancelKeepAlive();
        closeRecorder();
        if (old != null) {
            try { old.sendClose(WebSocket.NORMAL_CLOSURE, "bye"); } catch (Exception ignored) { }
        }
    }

    public boolean isConnected() {
        return connected.get();
    }

    private class FeedListener implements WebSocket.Listener {
        private final StringBuilder buffer = new StringBuilder();

        @Override
        public void onOpen(WebSocket ws) {
            webSocket = ws;
            connected.set(true);
            connecting.set(false);
            onConnected();
            openRecorder();
            log.info("[{}] WebSocket connected", getSource());
            String hello = getInitMessage();
            if (hello != null && !hello.isBlank()) ws.sendText(hello, true);
            scheduleKeepAlive(ws);
            ws.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            if (ws == webSocket) {
                buffer.append(data);
                if (last) {
                    String message = buffer.toString();
                    buffer.setLength(0);
                    handleFrame(message, true);
                }
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
            if (ws == webSocket) {
                webSocket = null;
                connected.set(false);
                connecting.set(false);
                cancelKeepAlive();
                closeRecorder();
                log.warn("[{}] WebSocket closed: {} {}", getSource(), statusCode, reason);
            }
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            if (ws == webSocket) {
                webSocket = null;
                connected.set(false);
                connecting.set(false);
                cancelKeepAlive();
                closeRecorder();
            }
            log.error("[{}] WebSocket error: {}", getSource(), error.toString());
        }
    }

    private void scheduleKeepAlive(WebSocket ws) {
        String message = getKeepAliveMessage();
        if (message == null || message.isBlank()) return;

        cancelKeepAlive();
        keepAliveTask = KEEP_ALIVE_EXECUTOR.scheduleAtFixedRate(() -> {
            if (ws != webSocket || ws.isOutputClosed()) {
                cancelKeepAlive();
                return;
            }
            ws.sendText(message, true).exceptionally(error -> {
                log.warn("[{}] Keep-alive send failed: {}", getSource(), error.toString());
                return null;
            });
        }, 25, 25, TimeUnit.SECONDS);
    }

    private void cancelKeepAlive() {
        ScheduledFuture<?> task = keepAliveTask;
        if (task != null) {
            task.cancel(false);
            keepAliveTask = null;
        }
    }

    // ── Frame handling ───────────────────────────────────────────────────────

    private void handleFrame(String message, boolean record) {
        if (record) record(message);
        try {
            FeedResult result = parseMessage(message);
            if (result == null || (result.laps().isEmpty() && result.pit().isEmpty())) return;

            Optional<RaceSession> activeSession = sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE);
            if (activeSession.isEmpty()) return;
            RaceSession session = activeSession.get();

            for (Lap lap : result.laps()) {
                if (!session.getKartNumber().equals(lap.getKartNumber())
                        && getSource() != Lap.TimingSource.APEX_TIMING
                        && getSource() != Lap.TimingSource.HAMMER_TIMING) continue;
                if (lapRepository.existsBySessionIdAndKartNumberAndLapNumber(
                        session.getId(), lap.getKartNumber(), lap.getLapNumber())) continue;

                lap.setSessionId(session.getId());
                lap.setTimestamp(Instant.now());
                lap.setSource(getSource());
                Lap saved = lapRepository.save(lap);

                log.info("[{}] Lap saved: kart={} lap={} time={}",
                        getSource(), saved.getKartNumber(), saved.getLapNumber(), saved.getFormattedLapTime());
                if (session.getKartNumber().equals(saved.getKartNumber())) {
                    sseEmitterService.broadcastLap(session.getId(), saved);
                } else if (saved.getCategoryColor() != null) {
                    sseEmitterService.broadcastCompetitorLap(session.getId(), saved);
                }
            }

            for (PitSignal signal : result.pit()) {
                applyPitSignal(session, signal);
            }
        } catch (Exception e) {
            log.error("[{}] Error processing frame: {}", getSource(), abbreviate(message), e);
        }
    }

    /**
     * Opens or closes a pit stop for our kart. Idempotent: an "entering" signal while a stop is already open,
     * or a "leaving" signal while none is open, is ignored. That makes repeated frames and reconnects harmless.
     */
    private void applyPitSignal(RaceSession session, PitSignal signal) {
        if (!session.getKartNumber().equals(signal.kartNumber())) return;

        boolean stopOpen = pitStopService.getOpenPitStop(session.getId(), session.getKartNumber()).isPresent();
        try {
            if (signal.entering() && !stopOpen) {
                pitStopService.enterBox(session, "Detected from live timing");
                log.info("[{}] Kart {} entered the pit", getSource(), signal.kartNumber());
            } else if (!signal.entering() && stopOpen) {
                pitStopService.exitBox(session, null);
                log.info("[{}] Kart {} left the pit", getSource(), signal.kartNumber());
            }
        } catch (IllegalStateException e) {
            log.debug("[{}] Pit signal ignored: {}", getSource(), e.getMessage());
        }
    }

    private static String abbreviate(String s) {
        return s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }

    // ── Frame recorder (karttracker.timing.record-frames=true) ───────────────

    private synchronized void openRecorder() {
        if (!recordFrames) return;
        try {
            Files.createDirectories(Path.of(recordDir));
            String name = getSource().name().toLowerCase() + "-"
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".jsonl";
            recorder = Files.newBufferedWriter(Path.of(recordDir, name));
            log.info("[{}] Recording frames to {}/{}", getSource(), recordDir, name);
        } catch (IOException e) {
            log.warn("[{}] Cannot open frame recorder: {}", getSource(), e.getMessage());
        }
    }

    private synchronized void record(String message) {
        if (recorder == null) return;
        try {
            recorder.write(objectMapper.writeValueAsString(
                    Map.of("t", System.currentTimeMillis(), "d", message)));
            recorder.newLine();
            recorder.flush();
        } catch (IOException e) {
            log.warn("[{}] Frame recorder write failed: {}", getSource(), e.getMessage());
        }
    }

    private synchronized void closeRecorder() {
        if (recorder == null) return;
        try { recorder.close(); } catch (IOException ignored) { }
        recorder = null;
    }

    // ── Replay a recording as if it were live ────────────────────────────────

    public void replay(String fileName, double speed) {
        Path file = Path.of(recordDir).resolve(Path.of(fileName).getFileName().toString());
        if (!Files.isReadable(file)) throw new IllegalArgumentException("Recording not found: " + file);
        double factor = speed <= 0 ? 1 : speed;

        Thread thread = new Thread(() -> {
            log.info("[{}] Replaying {} at {}x", getSource(), file, factor);
            try (BufferedReader reader = Files.newBufferedReader(file)) {
                onConnected();
                long previous = -1;
                String line;
                while ((line = reader.readLine()) != null) {
                    JsonNode node = objectMapper.readTree(line);
                    long t = node.path("t").asLong();
                    if (previous > 0 && t > previous) Thread.sleep((long) ((t - previous) / factor));
                    previous = t;
                    handleFrame(node.path("d").asText(), false);
                }
                log.info("[{}] Replay finished", getSource());
            } catch (Exception e) {
                log.error("[{}] Replay failed: {}", getSource(), e.toString());
            }
        }, "replay-" + getSource());
        thread.setDaemon(true);
        thread.start();
    }
}
