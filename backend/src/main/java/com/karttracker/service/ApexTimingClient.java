package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Scope;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Apex Timing live socket, e.g. wss://live-data.apex-timing.com:8013/ (one port per track).
 * The URL is entered per session in the app. See {@link ApexFrameParser} for the protocol.
 * Pit entries and exits come from the feed itself, so no manual input is needed.
 */
@Slf4j
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ApexTimingClient extends TimingWebSocketClient {

    private static final ExecutorService POLL_EXECUTOR = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "apex-live-poll");
        thread.setDaemon(true);
        return thread;
    });
    private static final ExecutorService HISTORY_EXECUTOR = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "apex-lap-history");
        thread.setDaemon(true);
        return thread;
    });
    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(65);
    private static final Duration HISTORY_TIMEOUT = Duration.ofSeconds(30);
    private static final int HISTORY_BATCH_SIZE = 30;
    private static final int HISTORY_MAX_LAPS = 999;
    private static final long POLL_INTERVAL_MILLIS = 10_000;
    private static final long RETRY_DELAY_MILLIS = 5_000;

    private static final String ORIGIN = "https://www.apex-timing.com";
    private static final String HISTORY_HOST = "https://live-data.apex-timing.com";
    private static final String HISTORY_ENDPOINT = "/live-timing/commonv2/functions/request.php";
    private static final URI HISTORY_URI = URI.create(HISTORY_HOST + HISTORY_ENDPOINT);

    @Value("${karttracker.timing.apextiming.url:}")
    private String defaultUrl;

    /** Only needed if the server turns out to wait for a client message after connecting. */
    @Value("${karttracker.timing.apextiming.init-message:}")
    private String initMessage;

    private final ApexFrameParser parser;
    private final HttpClient pollHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final HttpClient historyHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final AtomicBoolean polling = new AtomicBoolean(false);
    private final AtomicLong pollGeneration = new AtomicLong();
    private final Set<String> historyRequests = ConcurrentHashMap.newKeySet();
    private volatile Future<?> pollTask;

    /**
     * @param pitInClass    CSS class of the status cell while a kart is in the pit (empty = ignore)
     * @param pitTimeClass  CSS class of the on-track-time cell while a kart is in the pit (empty = ignore)
     */
    public ApexTimingClient(
            @Value("${karttracker.timing.apextiming.pit-in-class:si}") String pitInClass,
            @Value("${karttracker.timing.apextiming.pit-time-class:to}") String pitTimeClass) {
        this.parser = new ApexFrameParser(pitInClass, pitTimeClass);
    }

    @Override protected Lap.TimingSource getSource() { return Lap.TimingSource.APEX_TIMING; }
    @Override protected String getDefaultWsUrl()     { return defaultUrl; }
    @Override protected String getOrigin()           { return ORIGIN; }
    @Override protected String getInitMessage()      { return initMessage; }
    @Override protected void onConnected()           { parser.reset(); }

    public Optional<String> teamNameForKart(String kartNumber) {
        return parser.teamNameForKart(kartNumber);
    }

    @Override
    protected void onConnectionFailure(String target, Throwable cause) {
        startPolling(target);
    }

    @Override
    public boolean isConnected() {
        return super.isConnected() || polling.get();
    }

    @Override
    public void disconnect() {
        pollGeneration.incrementAndGet();
        polling.set(false);
        Future<?> task = pollTask;
        pollTask = null;
        if (task != null) task.cancel(true);
        super.disconnect();
    }

    @Override
    protected FeedResult parseMessage(String message) {
        ApexFrameParser.Result result = parser.parseFrame(message);
        if (message != null && message.lines().anyMatch(line -> line.startsWith("grid|"))) {
            scheduleSelectedKartHistory();
        }
        List<Lap> laps = result.laps().stream()
                .map(p -> Lap.builder()
                        .kartNumber(p.kartNumber())
                        .lapNumber(p.lapNumber())
                        .lapTimeMs(p.lapTimeMs())
                        .categoryColor(p.categoryColor())
                        .build())
                .toList();
        List<PitSignal> pit = result.pitEvents().stream()
                .map(e -> new PitSignal(
                        e.kartNumber(), e.entering(), parser.teamNameForKart(e.kartNumber()).orElse(null)))
                .toList();
        List<PitCountSignal> pitCounts = result.pitStopCounts().stream()
                .map(count -> new PitCountSignal(count.kartNumber(), count.count()))
                .toList();
        return new FeedResult(
                laps,
                pit,
                pitCounts,
                result.comments(),
                result.fieldParticipants(),
                result.fullFieldSnapshot());
    }

    private void scheduleSelectedKartHistory() {
        if (getSessionId() == null) return;
        Optional<RaceSession> active = sessionRepository.findById(getSessionId())
                .filter(session -> session.getStatus() == RaceSession.SessionStatus.ACTIVE);
        if (active.isEmpty()) return;

        RaceSession session = active.get();
        if (session.getTimingSource() != Lap.TimingSource.APEX_TIMING
                || !historyRequests.add(session.getId())) return;

        Optional<ApexFrameParser.KartInfo> kart = parser.kartInfoFor(session.getKartNumber());
        if (kart.isEmpty()) {
            historyRequests.remove(session.getId());
            log.warn("[APEX_TIMING] No live-grid row found for kart {}; cannot preload its lap history",
                    session.getKartNumber());
            return;
        }

        try {
            HISTORY_EXECUTOR.submit(() -> {
                try {
                    fetchSelectedKartHistory(session, kart.get());
                } catch (IOException | InterruptedException | IllegalArgumentException e) {
                    historyRequests.remove(session.getId());
                    if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                    log.warn("[APEX_TIMING] Could not preload lap history for kart {}: {}",
                            session.getKartNumber(), e.toString());
                }
            });
        } catch (RejectedExecutionException e) {
            historyRequests.remove(session.getId());
            log.error("[APEX_TIMING] Could not schedule lap-history request: {}", e.toString());
        }
    }

    private void fetchSelectedKartHistory(RaceSession session, ApexFrameParser.KartInfo kart)
            throws IOException, InterruptedException {
        String socketUrl = session.getTimingUrl();
        if (socketUrl == null || socketUrl.isBlank()) socketUrl = defaultUrl;
        if (socketUrl == null || socketUrl.isBlank()) {
            throw new IllegalArgumentException("The ApexTiming feed URL is not configured");
        }
        URI socketUri = URI.create(socketUrl);
        int statisticsPort = socketUri.getPort() - 3;
        if (statisticsPort < 1) {
            throw new IllegalArgumentException("The ApexTiming feed URL does not include a valid track port");
        }

        List<ApexStatisticsParser.ParsedLap> history = List.of();
        List<ApexStatisticsParser.PitRow> pitRows = List.of();
        for (int requested = HISTORY_BATCH_SIZE; requested <= HISTORY_MAX_LAPS;
             requested = Math.min(requested + HISTORY_BATCH_SIZE, HISTORY_MAX_LAPS)) {
            try {
                String request = "D#-" + requested + "#D" + kart.rowId() + ".L";
                String form = "port=" + formEncode(Integer.toString(statisticsPort))
                        + "&request=" + formEncode(request);
                HttpRequest httpRequest = HttpRequest.newBuilder(HISTORY_URI)
                        .timeout(HISTORY_TIMEOUT)
                        .header("User-Agent", "Mozilla/5.0 (compatible; KartTracker)")
                        .header("Origin", ORIGIN)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(form))
                        .build();

                HttpResponse<String> response = historyHttpClient.send(
                        httpRequest, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) {
                    throw new IOException("ApexTiming returned HTTP " + response.statusCode());
                }
                if (response.body().trim().equalsIgnoreCase("error")) {
                    throw new IOException("ApexTiming rejected the request for " + requested + " laps");
                }

                List<ApexStatisticsParser.ParsedLap> rows =
                        ApexStatisticsParser.parseLapRows(response.body(), kart.rowId());
                List<ApexStatisticsParser.PitRow> parsedPits =
                        ApexStatisticsParser.parsePitRows(response.body(), kart.rowId());
                if (!parsedPits.isEmpty()) pitRows = parsedPits;
                if (rows.isEmpty() && !response.body().isBlank()) {
                    throw new IOException("ApexTiming returned no lap rows for the selected kart");
                }
                if (!rows.isEmpty()) history = rows;
                if (rows.size() < requested || requested == HISTORY_MAX_LAPS) break;
            } catch (IOException e) {
                if (history.isEmpty()) throw e;
                log.warn("[APEX_TIMING] Lap-history pagination stopped after {} laps: {}",
                        history.size(), e.toString());
                break;
            }
        }

        if (!history.isEmpty()) {
            ApexStatisticsParser.ParsedLap latest = history.get(history.size() - 1);
            parser.seedLapProgressForKart(session.getKartNumber(), latest.lapNumber(), latest.lapTimeMs());
        }

        List<Lap> laps = history.stream()
                .map(parsed -> Lap.builder()
                        .kartNumber(session.getKartNumber())
                        .lapNumber(parsed.lapNumber())
                        .lapTimeMs(parsed.lapTimeMs())
                        .categoryColor(kart.categoryColor())
                        .build())
                .toList();
        processHistoricalLaps(session.getId(), laps);
        if (!pitRows.isEmpty()) {
            pitLapDetectionService.reconcileProviderPitRows(
                    session.getId(), session.getKartNumber(), pitRows);
        }
        log.info("[APEX_TIMING] Preloaded {} historical laps for kart {}",
                laps.size(), session.getKartNumber());
    }

    private static String formEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private void startPolling(String target) {
        if (!polling.compareAndSet(false, true)) return;

        URI socketUri;
        ApexAjaxPollProtocol.State state = newPollState();
        URI firstRequest;
        try {
            socketUri = URI.create(target);
            firstRequest = state.nextRequest(socketUri, System.currentTimeMillis());
        } catch (IllegalArgumentException e) {
            polling.set(false);
            log.error("[APEX_TIMING] Cannot start HTTP polling for {}: {}", target, e.getMessage());
            return;
        }

        long generation = pollGeneration.incrementAndGet();
        startAlternativeFeed();
        log.info("[APEX_TIMING] Falling back to HTTP polling at {}", firstRequest.getHost() + firstRequest.getPath());
        try {
            pollTask = POLL_EXECUTOR.submit(() -> poll(socketUri, state, firstRequest, generation));
        } catch (RejectedExecutionException e) {
            polling.set(false);
            stopAlternativeFeed();
            log.error("[APEX_TIMING] Could not start HTTP poller: {}", e.toString());
        }
    }

    private void poll(URI socketUri, ApexAjaxPollProtocol.State state, URI nextRequest, long generation) {
        boolean replayingHistory = false;
        try {
            while (isCurrentPoll(generation)) {
                boolean skipPollPause = false;
                try {
                    HttpRequest request = HttpRequest.newBuilder(nextRequest)
                            .timeout(POLL_TIMEOUT)
                            .header("User-Agent", "Mozilla/5.0 (compatible; KartTracker)")
                            .GET()
                            .build();
                    HttpResponse<String> response = pollHttpClient.send(
                            request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() != 200) {
                        throw new IOException("HTTP " + response.statusCode());
                    }

                    Optional<ApexAjaxPollProtocol.Response> pollResponse =
                            ApexAjaxPollProtocol.parseResponse(response.body());
                    if (pollResponse.isPresent()) {
                        ApexAjaxPollProtocol.Response message = pollResponse.get();
                        boolean initialSnapshot = state.accept(message);
                        if ("REFRESH_BROWSER".equals(message.frame())) {
                            onConnected();
                            state = newPollState();
                            replayingHistory = false;
                        } else {
                            if (replayingHistory) {
                                try {
                                    processHistoricalFrame(message.frame());
                                } finally {
                                    parser.endHistoricalReplay();
                                }
                                replayingHistory = false;
                            } else {
                                processFrame(message.frame());
                                if (initialSnapshot) {
                                    parser.beginHistoricalReplay();
                                    state.rewindToStart();
                                    replayingHistory = true;
                                    skipPollPause = true;
                                    log.info("[APEX_TIMING] Replaying buffered lap history from race start");
                                }
                            }
                        }
                    }

                    if (!skipPollPause && !pause(POLL_INTERVAL_MILLIS)) return;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (IOException | IllegalArgumentException e) {
                    if (isCurrentPoll(generation)) {
                        log.warn("[APEX_TIMING] HTTP poll failed: {}", e.toString());
                    }
                    if (!pause(RETRY_DELAY_MILLIS)) return;
                }

                if (isCurrentPoll(generation)) {
                    nextRequest = state.nextRequest(socketUri, System.currentTimeMillis());
                }
            }
        } finally {
            if (pollGeneration.get() == generation) {
                polling.set(false);
                pollTask = null;
                stopAlternativeFeed();
            }
        }
    }

    private ApexAjaxPollProtocol.State newPollState() {
        long clientId = ThreadLocalRandom.current().nextLong(1, 1_000_000_000L);
        return new ApexAjaxPollProtocol.State(System.currentTimeMillis(), clientId);
    }

    private boolean isCurrentPoll(long generation) {
        return polling.get() && pollGeneration.get() == generation && !Thread.currentThread().isInterrupted();
    }

    private static boolean pause(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
