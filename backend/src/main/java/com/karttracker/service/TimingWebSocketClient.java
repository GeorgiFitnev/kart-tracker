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
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;

/**
 * Base class for the live timing WebSocket clients.
 * Uses the JDK WebSocket client so the browser's Origin header can be sent.
 * Subclasses turn raw text frames into laps and pit signals; this class does the connection,
 * session filtering, deduplication, persistence, pit-stop bookkeeping, SSE broadcast, recording and replay.
 */
@Slf4j
public abstract class TimingWebSocketClient {

    private static final ConcurrentHashMap<String, Object> LAP_SAVE_LOCKS = new ConcurrentHashMap<>();

    private static final ScheduledExecutorService KEEP_ALIVE_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "timing-websocket-keepalive");
                thread.setDaemon(true);
                return thread;
            });

    /** The feed says a kart entered (entering = true) or left (false) the pit. */
    public record PitSignal(String kartNumber, boolean entering, String teamName) {
        public PitSignal(String kartNumber, boolean entering) {
            this(kartNumber, entering, null);
        }
    }

    /** The feed reports its cumulative pit-stop count for a kart. */
    public record PitCountSignal(String kartNumber, int count) { }

    /** What one frame contained. */
    protected record FeedResult(
            List<Lap> laps,
            List<PitSignal> pit,
            List<PitCountSignal> pitCounts,
            List<ApexFrameParser.TimingComment> comments,
            List<FieldStateService.ParticipantUpdate> fieldParticipants,
            boolean fullFieldSnapshot) {
        protected FeedResult(List<Lap> laps, List<PitSignal> pit, List<PitCountSignal> pitCounts) {
            this(laps, pit, pitCounts, List.of(), List.of(), false);
        }

        protected FeedResult(
                List<Lap> laps,
                List<PitSignal> pit,
                List<PitCountSignal> pitCounts,
                List<ApexFrameParser.TimingComment> comments
        ) {
            this(laps, pit, pitCounts, comments, List.of(), false);
        }

        protected FeedResult(List<Lap> laps, List<PitSignal> pit) {
            this(laps, pit, List.of(), List.of(), List.of(), false);
        }

        static FeedResult laps(List<Lap> laps) {
            return new FeedResult(laps, List.of(), List.of(), List.of(), List.of(), false);
        }
    }

    @Autowired protected LapRepository lapRepository;
    @Autowired protected SseEmitterService sseEmitterService;
    @Autowired protected RaceSessionRepository sessionRepository;
    @Autowired protected PitStopService pitStopService;
    @Autowired protected PitLapDetectionService pitLapDetectionService;
    @Autowired protected TimingMessageService timingMessageService;
    @Autowired protected FieldStateService fieldStateService;
    @Autowired protected ObjectMapper objectMapper;

    @Value("${karttracker.timing.record-frames:false}")
    private boolean recordFrames;

    @Value("${karttracker.timing.record-dir:./data/frames}")
    private String recordDir;

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private volatile String sessionId;
    private final Set<String> subscribedSessionIds = ConcurrentHashMap.newKeySet();
    private volatile WebSocket webSocket;
    private volatile ScheduledFuture<?> keepAliveTask;
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean connecting = new AtomicBoolean(false);
    private final AtomicLong connectionGeneration = new AtomicLong();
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

    /** Called when the provider's WebSocket fails before or after opening. */
    protected void onConnectionFailure(String target, Throwable cause) { }

    // ── Connection ───────────────────────────────────────────────────────────

    /** Non-blocking. Safe to call repeatedly (the reconnect scheduler does). */
    public void connect(String url) {
        connect(url, getOrigin());
    }

    /** Connects with a page-specific Origin when one is known. */
    public void connect(String url, String origin) {
        String target = (url == null || url.isBlank()) ? getDefaultWsUrl() : url.trim();
        if (target == null || target.isBlank()) {
            log.error("[{}] No timing URL configured for this session", getSource());
            return;
        }
        if (connected.get() || !connecting.compareAndSet(false, true)) return;

        long generation = connectionGeneration.incrementAndGet();
        var builder = httpClient.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10));
        if (origin != null && !origin.isBlank()) builder.header("Origin", origin);

        log.info("[{}] Connecting to {}", getSource(), target);
        builder.buildAsync(URI.create(target), new FeedListener(target, generation)).whenComplete((ws, ex) -> {
            if (ex != null && connectionGeneration.get() == generation) {
                connecting.set(false);
                log.error("[{}] Failed to connect to {}: {}", getSource(), target, ex.toString());
                onConnectionFailure(target, ex);
            }
        });
    }

    public void disconnect() {
        connectionGeneration.incrementAndGet();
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

    public final void setSessionId(String sessionId) {
        this.sessionId = sessionId;
        if (sessionId != null) this.subscribedSessionIds.add(sessionId);
    }

    public final void subscribeSession(String sessionId) {
        if (sessionId != null) {
            this.subscribedSessionIds.add(sessionId);
            if (this.sessionId == null) this.sessionId = sessionId;
        }
    }

    public final void unsubscribeSession(String sessionId) {
        if (sessionId != null) {
            subscribedSessionIds.remove(sessionId);
            if (sessionId.equals(this.sessionId)) {
                this.sessionId = subscribedSessionIds.stream().findFirst().orElse(null);
            }
        }
    }

    public final Set<String> subscribedSessionIds() {
        return Set.copyOf(subscribedSessionIds);
    }

    protected final String getSessionId() {
        return sessionId;
    }

    private class FeedListener implements WebSocket.Listener {
        private final StringBuilder buffer = new StringBuilder();
        private final String target;
        private final long generation;

        private FeedListener(String target, long generation) {
            this.target = target;
            this.generation = generation;
        }

        @Override
        public void onOpen(WebSocket ws) {
            if (connectionGeneration.get() != generation) {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "superseded");
                return;
            }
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
                onConnectionFailure(target, new IOException("WebSocket closed: " + statusCode + " " + reason));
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
                onConnectionFailure(target, error);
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
        handleFrame(message, record, false);
    }

    private void handleFrame(String message, boolean record, boolean historicalReplay) {
        if (record) record(message);
        try {
            FeedResult result = parseMessage(message);
            processFeedResult(result, historicalReplay, null);
        } catch (Exception e) {
            log.error("[{}] Error processing frame: {}", getSource(), abbreviate(message), e);
        }
    }

    protected final void processHistoricalLaps(String expectedSessionId, List<Lap> laps) {
        try {
            processFeedResult(FeedResult.laps(laps), true, expectedSessionId);
        } catch (Exception e) {
            log.error("[{}] Error processing historical laps for session {}",
                    getSource(), expectedSessionId, e);
        }
    }

    private void processFeedResult(FeedResult result, boolean historicalReplay, String expectedSessionId) {
        Set<String> targets = subscribedSessionIds.isEmpty()
                ? (sessionId == null ? Set.of() : Set.of(sessionId))
                : Set.copyOf(subscribedSessionIds);
        for (String targetSessionId : targets) {
            if (expectedSessionId != null && !expectedSessionId.equals(targetSessionId)) continue;
            this.sessionId = targetSessionId;
            processFeedResultForSession(result, historicalReplay, targetSessionId);
        }
    }

    private void processFeedResultForSession(
            FeedResult result, boolean historicalReplay, String expectedSessionId) {
        if (result == null || (result.laps().isEmpty() && result.pit().isEmpty()
                && result.pitCounts().isEmpty() && result.comments().isEmpty()
                && result.fieldParticipants().isEmpty() && !result.fullFieldSnapshot())) return;

        if (sessionId == null) return;
        Optional<RaceSession> activeSession = sessionRepository.findById(sessionId)
                .filter(candidate -> candidate.getStatus() == RaceSession.SessionStatus.ACTIVE);
        if (activeSession.isEmpty()) return;
        RaceSession session = activeSession.get();
        if (expectedSessionId != null && !expectedSessionId.equals(session.getId())) return;

        if (!result.comments().isEmpty()) {
            timingMessageService.ingest(session.getId(), session.getKartNumber(), result.comments());
        }

        for (PitCountSignal signal : result.pitCounts()) {
            if (getSource() != Lap.TimingSource.APEX_TIMING
                    || !session.getKartNumber().equals(signal.kartNumber())) continue;
            if (!Objects.equals(session.getReportedPitStopCount(), signal.count())) {
                session.setReportedPitStopCount(signal.count());
                session = sessionRepository.save(session);
            }
            sseEmitterService.broadcastPitCount(session.getId(), signal.kartNumber(), signal.count());
        }

        boolean selectedKartLapChanged = false;
        for (Lap lap : result.laps()) {
            if (!session.getKartNumber().equals(lap.getKartNumber())
                    && getSource() != Lap.TimingSource.APEX_TIMING
                    && getSource() != Lap.TimingSource.HAMMER_TIMING) continue;
            if (pitStopService.isPitLap(session.getId(), lap.getKartNumber(), lap.getLapNumber())) {
                lap.setPitLap(true);
                lap.setPitLapAutoDetected(false);
                lap.setPitLapManuallySet(false);
            }
            Lap saved;
            String lapKey = session.getId() + "\u001f" + lap.getKartNumber() + "\u001f" + lap.getLapNumber();
            Object lapLock = LAP_SAVE_LOCKS.computeIfAbsent(lapKey, ignored -> new Object());
            synchronized (lapLock) {
                Optional<Lap> existing = lapRepository.findBySessionIdAndKartNumberAndLapNumber(
                        session.getId(), lap.getKartNumber(), lap.getLapNumber());
                if (existing.isPresent()) {
                    Lap stored = existing.get();
                    if (stored.getSource() == getSource()) {
                        boolean unchanged = Objects.equals(stored.getLapTimeMs(), lap.getLapTimeMs())
                                && Objects.equals(stored.getCategoryColor(), lap.getCategoryColor())
                                && (!lap.isPitLap() || stored.isPitLap());
                        if (unchanged) continue;
                        stored.setLapTimeMs(lap.getLapTimeMs());
                        stored.setCategoryColor(lap.getCategoryColor());
                        if (lap.isPitLap()) {
                            stored.setPitLap(true);
                            stored.setPitLapAutoDetected(false);
                            stored.setPitLapManuallySet(false);
                            stored.setPitLapSource(lap.getPitLapSource());
                        }
                    } else if (!historicalReplay || stored.getSource() == Lap.TimingSource.MANUAL) {
                        if (!lap.isPitLap() || (stored.isPitLap() && !stored.isPitLapAutoDetected())) continue;
                        stored.setPitLap(true);
                        stored.setPitLapAutoDetected(false);
                        stored.setPitLapManuallySet(false);
                    } else {
                        boolean eventConfirmsAutoFlag = lap.isPitLap() && stored.isPitLapAutoDetected();
                        if (Objects.equals(stored.getLapTimeMs(), lap.getLapTimeMs())
                                && Objects.equals(stored.getCategoryColor(), lap.getCategoryColor())
                                && (stored.isPitLap() || !lap.isPitLap())
                                && !eventConfirmsAutoFlag) continue;
                        stored.setLapTimeMs(lap.getLapTimeMs());
                        stored.setCategoryColor(lap.getCategoryColor());
                        if (lap.isPitLap()) {
                            stored.setPitLap(true);
                            stored.setPitLapAutoDetected(false);
                            stored.setPitLapManuallySet(false);
                            stored.setPitLapSource(lap.getPitLapSource());
                        }
                    }
                    saved = lapRepository.save(stored);
                } else {
                    lap.setSessionId(session.getId());
                    lap.setTimestamp(Instant.now());
                    lap.setSource(getSource());
                    saved = lapRepository.save(lap);
                }
            }

            log.info("[{}] Lap saved: kart={} lap={} time={}",
                    getSource(), saved.getKartNumber(), saved.getLapNumber(), saved.getFormattedLapTime());
            if (!historicalReplay && fieldStateService != null) {
                fieldStateService.recordLap(session.getId(), saved);
            }
            if (session.getKartNumber().equals(saved.getKartNumber())) {
                selectedKartLapChanged = true;
                sseEmitterService.broadcastLap(session.getId(), saved);
            } else {
                sseEmitterService.broadcastCompetitorLap(session.getId(), saved);
            }
        }

        if (selectedKartLapChanged) {
            pitLapDetectionService.detectPitLaps(session.getId(), session.getKartNumber());
        }

        if (!historicalReplay) {
            for (PitSignal signal : result.pit()) {
                applyPitSignal(session, signal);
            }

            if (fieldStateService != null
                    && (result.fullFieldSnapshot() || !result.fieldParticipants().isEmpty())) {
                fieldStateService.applyProviderUpdates(
                        session.getId(),
                        result.fieldParticipants(),
                        result.fullFieldSnapshot(),
                        Instant.now());
                sseEmitterService.broadcastFieldState(
                        session.getId(), fieldStateService.getField(session.getId()));
            }

            if (sseEmitterService != null
                    && (!result.laps().isEmpty() || !result.pit().isEmpty()
                    || !result.pitCounts().isEmpty() || result.fullFieldSnapshot()
                    || !result.fieldParticipants().isEmpty())) {
                sseEmitterService.requestAdjustedStandingsUpdate(session.getId());
            }
        }
    }

    protected final void processFrame(String message) {
        handleFrame(message, true);
    }

    protected final void processHistoricalFrame(String message) {
        handleFrame(message, true, true);
    }

    protected final void startAlternativeFeed() {
        onConnected();
        openRecorder();
    }

    protected final void stopAlternativeFeed() {
        closeRecorder();
    }

    /**
     * Opens or closes a pit stop for a kart. Idempotent: an "entering" signal while a stop is already open,
     * or a "leaving" signal while none is open, is ignored. That makes repeated frames and reconnects harmless.
     */
    private void applyPitSignal(RaceSession session, PitSignal signal) {
        if (signal.kartNumber() == null || signal.kartNumber().isBlank()) return;

        boolean stopOpen = pitStopService.getOpenPitStop(session.getId(), signal.kartNumber()).isPresent();
        try {
            if (signal.entering() && !stopOpen) {
                var stop = pitStopService.enterBox(
                        session, signal.kartNumber(), signal.teamName(), "Detected from live timing");
                if (fieldStateService != null) {
                    fieldStateService.updatePitState(
                            session.getId(), signal.kartNumber(), signal.teamName(), true, stop.getEntryTime());
                }
                log.info("[{}] Kart {} entered the pit", getSource(), signal.kartNumber());
            } else if (!signal.entering() && stopOpen) {
                pitStopService.exitBox(session, signal.kartNumber(), null);
                if (fieldStateService != null) {
                    fieldStateService.updatePitState(
                            session.getId(), signal.kartNumber(), signal.teamName(), false, Instant.now());
                }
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
