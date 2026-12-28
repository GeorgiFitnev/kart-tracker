package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LiveTimingService {

    private final ApexTimingClient apexTimingClient;
    private final HammerTimingClient hammerTimingClient;
    private final RaceSessionRepository sessionRepository;
    private final AccountRepository accountRepository;
    private final PitStopService pitStopService;
    private final LaneQueueService laneQueueService;
    private final LaneShareService laneShareService;
    private final SseEmitterService sseEmitterService;
    private final FeedConnectionManager feedConnectionManager;
    private final ConcurrentHashMap<String, TimingWebSocketClient> clients = new ConcurrentHashMap<>();

    @Autowired
    private ObjectProvider<ApexTimingClient> apexClientProvider;

    @Autowired
    private ObjectProvider<HammerTimingClient> hammerClientProvider;

    /** Start a session from a provider link; provider detection is authoritative in the backend. */
    public RaceSession startSession(String kartNumber, String sessionName, String timingUrl) {
        Lap.TimingSource timingSource = TimingSourceDetector.detect(timingUrl);
        return startSession(kartNumber, sessionName, timingSource, timingUrl);
    }

    @Transactional
    public RaceSession startSession(String ownerId, String kartNumber, String sessionName, String timingUrl) {
        Lap.TimingSource timingSource = TimingSourceDetector.detect(timingUrl);
        return startSession(ownerId, kartNumber, sessionName, timingSource, timingUrl);
    }

    /** Create and activate a session and connect the chosen timing source to the given URL. */
    public synchronized RaceSession startSession(String kartNumber, String sessionName,
                                                 Lap.TimingSource timingSource, String timingUrl) {
        return startSession(null, kartNumber, sessionName, timingSource, timingUrl);
    }

    @Transactional
    public synchronized RaceSession startSession(String ownerId, String kartNumber, String sessionName,
                                                 Lap.TimingSource timingSource, String timingUrl) {
        if (ownerId != null && accountRepository.findByIdForUpdate(ownerId).isEmpty()) {
            throw new IllegalArgumentException("Account not found");
        }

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

        activeSessions(ownerId).forEach(s -> {
            pitStopService.completeSessionKarts(s.getId());
            laneShareService.revokeSessionShare(s.getId());
            s.setStatus(RaceSession.SessionStatus.FINISHED);
            s.setFinishedAt(Instant.now());
            sessionRepository.save(s);
            sseEmitterService.broadcastLaneClosed(s.getId());
            disconnectSession(s.getId());
            log.info("Closed previous active session: {}", s.getId());
        });

        RaceSession session = RaceSession.builder()
                .id(UUID.randomUUID().toString())
                .ownerId(ownerId)
                .name(sessionName)
                .kartNumber(kartNumber)
                .timingSource(timingSource)
                .timingUrl(resolvedUrl == null || resolvedUrl.isBlank() ? null : resolvedUrl.trim())
                .timingOrigin(timingOrigin)
                .originalPageUrl(timingUrl)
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
            laneShareService.revokeSessionShare(sessionId);
            session.setStatus(RaceSession.SessionStatus.FINISHED);
            session.setFinishedAt(Instant.now());
            sessionRepository.save(session);
            sseEmitterService.broadcastLaneClosed(sessionId);
            disconnectSession(sessionId);
            log.info("Finished session {}", sessionId);
        });
    }

    public Optional<RaceSession> getActiveSession() {
        return sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE);
    }

    public Optional<RaceSession> getActiveSession(String ownerId) {
        return ownerId == null
                ? getActiveSession()
                : sessionRepository.findByOwnerIdAndStatus(ownerId, RaceSession.SessionStatus.ACTIVE);
    }

    public List<RaceSession> getSessions(String ownerId) {
        return ownerId == null
                ? sessionRepository.findAllByOrderByCreatedAtDesc()
                : sessionRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId);
    }

    /** Feed a recorded frame file through the parser as if it were live (needs an active session). */
    public void replay(Lap.TimingSource source, String fileName, double speed) {
        replay(null, source, fileName, speed);
    }

    public void replay(String ownerId, Lap.TimingSource source, String fileName, double speed) {
        RaceSession session = getActiveSession(ownerId)
                .orElseThrow(() -> new IllegalStateException("No active session"));
        if (session.getTimingSource() != source) {
            throw new IllegalArgumentException("Replay source does not match the active session");
        }
        TimingWebSocketClient client = clientFor(session);
        client.replay(fileName, speed);
    }

    /** Reconnect dropped sockets every 30 s while a session is active. */
    @Scheduled(fixedDelay = 30_000)
    public void maintainConnections() {
        sessionRepository.findAllByStatus(RaceSession.SessionStatus.ACTIVE).stream()
                .filter(session -> session.getOwnerId() != null)
                .forEach(this::connectSource);
    }

    private void connectSource(RaceSession session) {
        switch (session.getTimingSource()) {
            case APEX_TIMING -> {
                TimingWebSocketClient client = clientFor(session);
                if (!client.isConnected()) {
                    ApexTimingClient apex = (ApexTimingClient) client;
                    if (session.getTimingOrigin() == null) apex.connect(session.getTimingUrl());
                    else apex.connect(session.getTimingUrl(), session.getTimingOrigin());
                }
            }
            case HAMMER_TIMING -> {
                TimingWebSocketClient client = clientFor(session);
                if (!client.isConnected()) ((HammerTimingClient) client).connect(session.getTimingUrl());
            }
            case MANUAL -> log.debug("Manual source — no WebSocket connection needed");
        }
    }

    private TimingWebSocketClient clientFor(RaceSession session) {
        return clients.computeIfAbsent(session.getId(), ignored -> {
            if (feedConnectionManager == null) {
                TimingWebSocketClient client;
                if (session.getTimingSource() == Lap.TimingSource.APEX_TIMING) {
                    client = apexClientProvider == null ? apexTimingClient : apexClientProvider.getObject();
                } else if (session.getTimingSource() == Lap.TimingSource.HAMMER_TIMING) {
                    client = hammerClientProvider == null ? hammerTimingClient : hammerClientProvider.getObject();
                } else {
                    throw new IllegalArgumentException("Manual sessions do not have a timing client");
                }
                client.setSessionId(session.getId());
                return client;
            }
            TimingWebSocketClient client = feedConnectionManager.subscribe(
                    session.getTimingSource(),
                    session.getTimingUrl(),
                    session.getId(),
                    session.getTimingOrigin());
            return client;
        });
    }

    private void disconnectSession(String sessionId) {
        if (feedConnectionManager != null) sessionRepository.findById(sessionId).ifPresent(session -> {
            if (session.getTimingUrl() != null) {
                feedConnectionManager.unsubscribe(
                        session.getTimingSource(), session.getTimingUrl(), sessionId);
            }
        });
        TimingWebSocketClient client = clients.remove(sessionId);
        if (client != null && client.subscribedSessionIds().isEmpty()) client.disconnect();
    }

    private List<RaceSession> activeSessions(String ownerId) {
        return ownerId == null
                ? sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE).stream().toList()
                : sessionRepository.findAllByOwnerIdAndStatus(ownerId, RaceSession.SessionStatus.ACTIVE);
    }
}
