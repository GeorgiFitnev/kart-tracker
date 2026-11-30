package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.Lap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * ApexTiming WebSocket client.
 *
 * ApexTiming broadcasts lap completions as JSON frames.
 * Adapt parseMessage() to match the actual feed format once you have
 * access to the live stream — the structure below is a reasonable default
 * based on ApexTiming's known JSON schema.
 *
 * Example frame (adjust field names to match your actual feed):
 * {
 *   "type": "LAP",
 *   "data": {
 *     "kart":     "42",
 *     "lap":      17,
 *     "laptime":  "1:23.456",   // or milliseconds as integer
 *     "best":     false
 *   }
 * }
 */
@Slf4j
@Component
public class ApexTimingClient extends TimingWebSocketClient {

    @Value("${karttracker.timing.apextiming.url}")
    private String wsUrl;

    private final ObjectMapper objectMapper;

    public ApexTimingClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected String getWsUrl() {
        return wsUrl;
    }

    @Override
    protected Lap.TimingSource getSource() {
        return Lap.TimingSource.APEX_TIMING;
    }

    @Override
    protected Lap parseMessage(String message) throws Exception {
        JsonNode root = objectMapper.readTree(message);

        // ── Adapt to actual ApexTiming frame format ──────────────────────
        String type = root.path("type").asText();
        if (!"LAP".equalsIgnoreCase(type)) {
            return null; // heartbeat, session info, etc. — ignore
        }

        JsonNode data = root.path("data");
        String kartNumber = data.path("kart").asText();
        int lapNumber = data.path("lap").asInt();

        // ApexTiming may send laptime as "m:ss.mmm" string or as integer ms
        long lapTimeMs;
        JsonNode laptimeNode = data.path("laptime");
        if (laptimeNode.isNumber()) {
            lapTimeMs = laptimeNode.asLong();
        } else {
            lapTimeMs = parseLapTimeString(laptimeNode.asText());
        }

        if (kartNumber.isBlank() || lapNumber <= 0 || lapTimeMs <= 0) {
            log.warn("[APEX] Skipping malformed lap frame: {}", message);
            return null;
        }

        return Lap.builder()
                .kartNumber(kartNumber)
                .lapNumber(lapNumber)
                .lapTimeMs(lapTimeMs)
                .build();
    }

    /**
     * Parse "m:ss.mmm" or "mm:ss.mmm" into milliseconds.
     * Handles formats like "1:23.456" or "01:23.456"
     */
    private long parseLapTimeString(String timeStr) {
        try {
            // Expected format: M:SS.mmm
            String[] parts = timeStr.split(":");
            long minutes = Long.parseLong(parts[0]);
            String[] secParts = parts[1].split("\\.");
            long seconds = Long.parseLong(secParts[0]);
            long millis = Long.parseLong(secParts[1]);
            return minutes * 60_000 + seconds * 1_000 + millis;
        } catch (Exception e) {
            throw new IllegalArgumentException("Cannot parse lap time: " + timeStr, e);
        }
    }
}
