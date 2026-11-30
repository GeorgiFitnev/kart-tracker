package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.Lap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * HammerTiming WebSocket client.
 *
 * HammerTiming uses a different JSON schema from ApexTiming.
 * Adapt parseMessage() once you have access to the live feed.
 *
 * Example frame (adjust to actual format):
 * {
 *   "event": "lap_completed",
 *   "kart_id": "42",
 *   "lap_no": 17,
 *   "lap_ms": 83456,
 *   "total_ms": 1420000
 * }
 */
@Slf4j
@Component
public class HammerTimingClient extends TimingWebSocketClient {

    @Value("${karttracker.timing.hammertiming.url}")
    private String wsUrl;

    private final ObjectMapper objectMapper;

    public HammerTimingClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected String getWsUrl() {
        return wsUrl;
    }

    @Override
    protected Lap.TimingSource getSource() {
        return Lap.TimingSource.HAMMER_TIMING;
    }

    @Override
    protected Lap parseMessage(String message) throws Exception {
        JsonNode root = objectMapper.readTree(message);

        // ── Adapt to actual HammerTiming frame format ─────────────────────
        String event = root.path("event").asText();
        if (!"lap_completed".equalsIgnoreCase(event)) {
            return null;
        }

        String kartNumber = root.path("kart_id").asText();
        int lapNumber = root.path("lap_no").asInt();
        long lapTimeMs = root.path("lap_ms").asLong();

        if (kartNumber.isBlank() || lapNumber <= 0 || lapTimeMs <= 0) {
            log.warn("[HAMMER] Skipping malformed lap frame: {}", message);
            return null;
        }

        return Lap.builder()
                .kartNumber(kartNumber)
                .lapNumber(lapNumber)
                .lapTimeMs(lapTimeMs)
                .build();
    }
}
