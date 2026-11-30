package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.RaceSessionRepository;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.WebSocketContainer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Base class for ApexTiming and HammerTiming WebSocket clients.
 * Subclasses implement parseMessage() to convert provider-specific
 * frames into Lap objects.
 */
@Slf4j
public abstract class TimingWebSocketClient {

    @Autowired
    protected LapRepository lapRepository;

    @Autowired
    protected SseEmitterService sseEmitterService;

    @Autowired
    protected RaceSessionRepository sessionRepository;

    private volatile WebSocketSession wsSession;
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean connecting = new AtomicBoolean(false);

    protected abstract String getWsUrl();
    protected abstract Lap.TimingSource getSource();

    /**
     * Parse a raw WebSocket message frame from the timing provider.
     * Return a Lap if the message represents a completed lap, null otherwise.
     *
     * The returned Lap should have kartNumber, lapNumber, lapTimeMs set.
     * sessionId and timestamp will be set by the base class.
     */
    protected abstract Lap parseMessage(String message) throws Exception;

    /** Non-blocking connect. Safe to call repeatedly (used by the reconnect scheduler). */
    public void connect() {
        if (connected.get() || !connecting.compareAndSet(false, true)) return;

        WebSocketContainer container = ContainerProvider.getWebSocketContainer();
        // Timing feeds can send large full-grid frames
        container.setDefaultMaxTextMessageBufferSize(2 * 1024 * 1024);
        StandardWebSocketClient client = new StandardWebSocketClient(container);

        client.execute(new TextWebSocketHandler() {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) {
                wsSession = session;
                connected.set(true);
                connecting.set(false);
                log.info("[{}] WebSocket connected to {}", getSource(), getWsUrl());
            }

            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                onMessage(message.getPayload());
            }

            @Override
            public void handleTransportError(WebSocketSession session, Throwable exception) {
                log.error("[{}] WebSocket transport error: {}", getSource(), exception.getMessage());
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
                connected.set(false);
                connecting.set(false);
                log.warn("[{}] WebSocket closed: {}", getSource(), status);
            }
        }, getWsUrl()).whenComplete((session, ex) -> {
            if (ex != null) {
                connecting.set(false);
                log.error("[{}] Failed to connect to {}: {}", getSource(), getWsUrl(), ex.getMessage());
            }
        });
    }

    public void disconnect() {
        WebSocketSession s = wsSession;
        if (s != null && s.isOpen()) {
            try {
                s.close();
            } catch (Exception e) {
                log.warn("[{}] Error closing WebSocket", getSource(), e);
            }
        }
        connected.set(false);
        connecting.set(false);
    }

    public boolean isConnected() {
        return connected.get();
    }

    private void onMessage(String message) {
        try {
            Lap lap = parseMessage(message);
            if (lap == null) return;

            Optional<RaceSession> activeSession = sessionRepository
                    .findByStatus(RaceSession.SessionStatus.ACTIVE);

            if (activeSession.isEmpty()) {
                log.debug("[{}] Received lap data but no active session", getSource());
                return;
            }

            RaceSession session = activeSession.get();
            if (!session.getKartNumber().equals(lap.getKartNumber())) {
                return; // not our kart
            }

            // Deduplicate: skip if this lap is already recorded
            if (lapRepository.existsBySessionIdAndKartNumberAndLapNumber(
                    session.getId(), lap.getKartNumber(), lap.getLapNumber())) {
                return;
            }

            lap.setSessionId(session.getId());
            lap.setTimestamp(Instant.now());
            lap.setSource(getSource());
            Lap saved = lapRepository.save(lap);

            log.info("[{}] Lap saved: kart={} lap={} time={}",
                    getSource(), saved.getKartNumber(), saved.getLapNumber(), saved.getFormattedLapTime());

            sseEmitterService.broadcastLap(session.getId(), saved);

        } catch (Exception e) {
            log.error("[{}] Error processing message: {}", getSource(), message, e);
        }
    }
}
