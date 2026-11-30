package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LiveTimingService {

    private final ApexTimingClient apexTimingClient;
    private final HammerTimingClient hammerTimingClient;
    private final RaceSessionRepository sessionRepository;

    /**
     * Create and activate a new race session for a kart.
     * Connects to the appropriate timing source.
     */
    public RaceSession startSession(String kartNumber, String sessionName,
                                    Lap.TimingSource timingSource, String liveTimingUrl,
                                    String city, Double latitude, Double longitude, String timeZone) {

        // Deactivate any existing active session
        sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE)
                .ifPresent(s -> {
                    s.setStatus(RaceSession.SessionStatus.FINISHED);
                    s.setFinishedAt(Instant.now());
                    sessionRepository.save(s);
                    log.info("Closed previous active session: {}", s.getId());
                });

        RaceSession session = RaceSession.builder()
                .id(UUID.randomUUID().toString())
                .name(sessionName)
                .kartNumber(kartNumber)
                .timingSource(timingSource)
                .liveTimingUrl(liveTimingUrl)
                .city(city)
                .latitude(latitude)
                .longitude(longitude)
                .timeZone(timeZone)
                .status(RaceSession.SessionStatus.ACTIVE)
                .createdAt(Instant.now())
                .startedAt(Instant.now())
                .build();
        sessionRepository.save(session);

        if (liveTimingUrl == null) {
            connectSource(timingSource);
        } else {
            log.info("Saved live-timing page for session {}; feed connection is not configured", session.getId());
        }

        log.info("Started session {} for kart {} via {}", session.getId(), kartNumber, timingSource);
        return session;
    }

    public void finishSession(String sessionId) {
        sessionRepository.findById(sessionId).ifPresent(session -> {
            session.setStatus(RaceSession.SessionStatus.FINISHED);
            session.setFinishedAt(Instant.now());
            sessionRepository.save(session);
            disconnectAll();
            log.info("Finished session {}", sessionId);
        });
    }

    public Optional<RaceSession> getActiveSession() {
        return sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE);
    }

    // ── Health check: reconnect dropped WS connections every 30s ──────────

    @Scheduled(fixedDelay = 30_000)
    public void maintainConnections() {
        Optional<RaceSession> active = sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE);
        if (active.isEmpty()) return;

        RaceSession session = active.get();
        if (session.getLiveTimingUrl() != null) return;
        connectSource(session.getTimingSource());
    }

    // ── Internal ─────────────────────────────────────────────────────────────

    private void connectSource(Lap.TimingSource source) {
        switch (source) {
            case APEX_TIMING -> {
                if (!apexTimingClient.isConnected()) {
                    log.info("Connecting ApexTiming WebSocket...");
                    apexTimingClient.connect();
                }
            }
            case HAMMER_TIMING -> {
                if (!hammerTimingClient.isConnected()) {
                    log.info("Connecting HammerTiming WebSocket...");
                    hammerTimingClient.connect();
                }
            }
            case MANUAL -> log.debug("Manual source — no WebSocket connection needed");
        }
    }

    private void disconnectAll() {
        apexTimingClient.disconnect();
        hammerTimingClient.disconnect();
    }
}
