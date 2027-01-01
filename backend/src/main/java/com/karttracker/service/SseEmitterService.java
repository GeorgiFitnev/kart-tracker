package com.karttracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.model.TimingMessage;
import com.karttracker.service.FieldStateService.FieldParticipant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class SseEmitterService {

    private static final long ADJUSTED_UPDATE_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(2);
    private static final ScheduledExecutorService ADJUSTED_UPDATE_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "adjusted-standings-sse");
                thread.setDaemon(true);
                return thread;
            });

    private final ObjectMapper objectMapper;

    // sessionId → list of active SSE emitters
    private final Map<String, List<SseEmitter>> sessionEmitters = new ConcurrentHashMap<>();
    private final Map<String, List<SseEmitter>> laneEmitters = new ConcurrentHashMap<>();
    private final Map<String, AdjustedUpdateThrottle> adjustedUpdateThrottles = new ConcurrentHashMap<>();

    public SseEmitter createEmitter(String sessionId) {
        return createEmitter(sessionId, sessionEmitters, false);
    }

    public SseEmitter createLaneEmitter(String sessionId) {
        return createEmitter(sessionId, laneEmitters, true);
    }

    public void broadcastLaneUpdate(String sessionId) {
        Map<String, String> payload = Map.of("sessionId", sessionId);
        broadcast(sessionId, "lane-update", payload);
        broadcast(sessionId, "lane-update", payload, laneEmitters);
    }

    public void broadcastLaneClosed(String sessionId) {
        broadcast(sessionId, "lane-closed", Map.of("sessionId", sessionId));
        List<SseEmitter> emitters = laneEmitters.remove(sessionId);
        if (emitters != null) emitters.forEach(SseEmitter::complete);
    }

    public void requestAdjustedStandingsUpdate(String sessionId) {
        List<SseEmitter> emitters = sessionEmitters.get(sessionId);
        if (emitters == null || emitters.isEmpty()) return;

        AdjustedUpdateThrottle throttle =
                adjustedUpdateThrottles.computeIfAbsent(sessionId, ignored -> new AdjustedUpdateThrottle());
        long now = System.nanoTime();
        boolean sendNow = false;
        synchronized (throttle) {
            long remaining = throttle.lastSentNanos + ADJUSTED_UPDATE_INTERVAL_NANOS - now;
            if (throttle.lastSentNanos == 0 || remaining <= 0) {
                throttle.lastSentNanos = now;
                sendNow = true;
            } else if (throttle.pending == null) {
                throttle.pending = ADJUSTED_UPDATE_EXECUTOR.schedule(
                        () -> sendTrailingAdjustedUpdate(sessionId, throttle),
                        remaining,
                        TimeUnit.NANOSECONDS);
            }
        }
        if (sendNow) sendAdjustedUpdate(sessionId);
    }

    public int emitterCount(String sessionId) {
        List<SseEmitter> emitters = sessionEmitters.get(sessionId);
        return emitters == null ? 0 : emitters.size();
    }

    public void broadcastLap(String sessionId, Lap lap) {
        broadcast(sessionId, "new-lap", Map.of(
                "id", lap.getId(),
                "kartNumber", lap.getKartNumber(),
                "lapNumber", lap.getLapNumber(),
                "lapTimeMs", lap.getLapTimeMs(),
                "lapTimeFormatted", lap.getFormattedLapTime(),
                "source", lap.getSource().name(),
                "pitLap", lap.isPitLap(),
                "timestamp", lap.getTimestamp().toEpochMilli()
        ));
    }

    public void broadcastCompetitorLap(String sessionId, Lap lap) {
        Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("id", lap.getId());
        payload.put("kartNumber", lap.getKartNumber());
        payload.put("lapNumber", lap.getLapNumber());
        payload.put("lapTimeMs", lap.getLapTimeMs());
        payload.put("source", lap.getSource().name());
        payload.put("pitLap", lap.isPitLap());
        payload.put("timestamp", lap.getTimestamp().toEpochMilli());
        if (lap.getCategoryColor() != null) {
            payload.put("categoryColor", lap.getCategoryColor());
        }
        broadcast(sessionId, "competitor-lap", payload);
    }

    public void broadcastFieldState(String sessionId, List<FieldParticipant> participants) {
        List<FieldTeam> teams = participants.stream()
                .map(participant -> new FieldTeam(
                        participant.transponder(),
                        participant.teamName(),
                        participant.category()))
                .toList();
        broadcast(sessionId, "field-state", Map.of(
                "sessionId", sessionId,
                "teams", teams));
    }

    public void broadcastPitEntry(String sessionId, PitStop pitStop) {
        broadcast(sessionId, "pit-entry", Map.of(
                "id", pitStop.getId(),
                "kartNumber", pitStop.getKartNumber(),
                "entryLapNumber", pitStop.getEntryLapNumber(),
                "entryTime", pitStop.getEntryTime().toEpochMilli()
        ));
    }

    public void broadcastPitExit(String sessionId, PitStop pitStop) {
        Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("id", pitStop.getId());
        payload.put("kartNumber", pitStop.getKartNumber());
        payload.put("exitLapNumber", pitStop.getExitLapNumber());
        payload.put("exitTime", pitStop.getExitTime().toEpochMilli());
        if (pitStop.getBoxDurationMs() != null) {
            payload.put("boxDurationMs", pitStop.getBoxDurationMs());
        }
        broadcast(sessionId, "pit-exit", payload);
    }

    public void broadcastPitCount(String sessionId, String kartNumber, int count) {
        broadcast(sessionId, "pit-count", Map.of(
                "kartNumber", kartNumber,
                "count", count
        ));
    }

    public void broadcastTimingMessage(String sessionId, TimingMessage message) {
        broadcast(sessionId, "timing-message", message);
    }

    public void broadcastOfficialRaceStart(String sessionId, LocalTime officialStartTime) {
        broadcast(sessionId, "official-race-start", Map.of(
                "sessionId", sessionId,
                "officialStartTime", officialStartTime.toString()
        ));
    }

    // ── Internal ─────────────────────────────────────────────────────────────

    private SseEmitter createEmitter(String sessionId, Map<String, List<SseEmitter>> emitterMap, boolean laneOnly) {
        SseEmitter emitter = new SseEmitter(0L);
        emitterMap.computeIfAbsent(sessionId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> removeEmitter(sessionId, emitter, emitterMap));
        emitter.onTimeout(() -> removeEmitter(sessionId, emitter, emitterMap));
        emitter.onError(e -> removeEmitter(sessionId, emitter, emitterMap));
        log.info("{} SSE client connected for session {}", laneOnly ? "Lane" : "Timing", sessionId);
        return emitter;
    }

    private void broadcast(String sessionId, String event, Object data) {
        broadcast(sessionId, event, data, sessionEmitters);
    }

    private void broadcast(String sessionId, String event, Object data, Map<String, List<SseEmitter>> emitterMap) {
        List<SseEmitter> emitters = emitterMap.get(sessionId);
        if (emitters == null || emitters.isEmpty()) return;

        List<SseEmitter> dead = new ArrayList<>();

        for (SseEmitter emitter : emitters) {
            try {
                String json = objectMapper.writeValueAsString(data);
                emitter.send(SseEmitter.event().name(event).data(json));
            } catch (IOException | IllegalStateException e) {
                log.debug("Removing failed SSE emitter for session {}: {}", sessionId, e.getMessage());
                dead.add(emitter);
            }
        }
        if (!dead.isEmpty()) {
            emitters.removeAll(dead);
        }
    }

    private void removeEmitter(String sessionId, SseEmitter emitter, Map<String, List<SseEmitter>> emitterMap) {
        List<SseEmitter> emitters = emitterMap.get(sessionId);
        if (emitters != null) {
            emitters.remove(emitter);
            log.info("SSE client disconnected from session {}", sessionId);
        }
    }

    private void sendTrailingAdjustedUpdate(String sessionId, AdjustedUpdateThrottle throttle) {
        synchronized (throttle) {
            throttle.lastSentNanos = System.nanoTime();
            throttle.pending = null;
        }
        sendAdjustedUpdate(sessionId);
    }

    private void sendAdjustedUpdate(String sessionId) {
        broadcast(sessionId, "adjusted-standings-update", Map.of("sessionId", sessionId));
    }

    private static final class AdjustedUpdateThrottle {
        private long lastSentNanos;
        private ScheduledFuture<?> pending;
    }

    public record FieldTeam(String transponder, String teamName, String category) { }
}
