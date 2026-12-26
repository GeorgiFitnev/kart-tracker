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
    private final PitStopService pitStopService;
    private final LaneQueueService laneQueueService;

    /** Start a session from a provider link; provider detection is authoritative in the backend. */
    public RaceSession startSession(String kartNumber, String sessionName, String timingUrl) {
        Lap.TimingSource timingSource = TimingSourceDetector.detect(timingUrl);
        return startSession(kartNumber, sessionName, timingSource, timingUrl);
    }

    /** Create and activate a session and connect the chosen timing source to the given URL. */
    public RaceSession startSession(String kartNumber, String sessionName,
                                    Lap.TimingSource timingSource, String timingUrl) {

        // Validate first: if the link cannot be resolved, the running session stays untouched.
        String resolvedUrl = switch (timingSource) {
            case APEX_TIMING -> timingUrl != null && !timingUrl.isBlank()
                    ? ApexUrlResolver.resolve(timingUrl)
                    : timingUrl;
            case HAMMER_TIMING -> hammerTimingClient.validatePageUrl(timingUrl);
            case MANUAL -> timingUrl;
        };
        String timingOrigin = timingSource == Lap.TimingSource.APEX_TIMING
                ? ApexUrlResolver.pageOrigin(timingUrl).orElse(null)
                : null;

        sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE).ifPresent(s -> {
            pitStopService.completeSessionKarts(s.getId());
            s.setStatus(RaceSession.SessionStatus.FINISHED);
            s.setFinishedAt(Instant.now());
            sessionRepository.save(s);
            log.info("Closed previous active session: {}", s.getId());
        });
        disconnectAll();   // the URL may differ from the previous session's

        RaceSession session = RaceSession.builder()
                .id(UUID.randomUUID().toString())
                .name(sessionName)
                .kartNumber(kartNumber)
                .timingSource(timingSource)
                .timingUrl(resolvedUrl == null || resolvedUrl.isBlank() ? null : resolvedUrl.trim())
                .timingOrigin(timingOrigin)
                .status(RaceSession.SessionStatus.ACTIVE)
                .createdAt(Instant.now())
                .startedAt(Instant.now())
                .build();
        sessionRepository.save(session);
        laneQueueService.resetForSession(session.getId());

        connectSource(session);
        log.info("Started session {} for kart {} via {}", session.getId(), kartNumber, timingSource);
        return session;
    }

    public void finishSession(String sessionId) {
        sessionRepository.findById(sessionId).ifPresent(session -> {
            pitStopService.completeSessionKarts(sessionId);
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

    /** Feed a recorded frame file through the parser as if it were live (needs an active session). */
    public void replay(Lap.TimingSource source, String fileName, double speed) {
        if (getActiveSession().isEmpty()) throw new IllegalStateException("No active session");
        switch (source) {
            case APEX_TIMING -> apexTimingClient.replay(fileName, speed);
            case HAMMER_TIMING -> hammerTimingClient.replay(fileName, speed);
            case MANUAL -> throw new IllegalArgumentException("MANUAL has nothing to replay");
        }
    }

    /** Reconnect dropped sockets every 30 s while a session is active. */
    @Scheduled(fixedDelay = 30_000)
    public void maintainConnections() {
        getActiveSession().ifPresent(this::connectSource);
    }

    private void connectSource(RaceSession session) {
        switch (session.getTimingSource()) {
            case APEX_TIMING -> {
                if (!apexTimingClient.isConnected()) {
                    if (session.getTimingOrigin() == null) apexTimingClient.connect(session.getTimingUrl());
                    else apexTimingClient.connect(session.getTimingUrl(), session.getTimingOrigin());
                }
            }
            case HAMMER_TIMING -> {
                if (!hammerTimingClient.isConnected()) hammerTimingClient.connect(session.getTimingUrl());
            }
            case MANUAL -> log.debug("Manual source — no WebSocket connection needed");
        }
    }

    private void disconnectAll() {
        apexTimingClient.disconnect();
        hammerTimingClient.disconnect();
    }
}
