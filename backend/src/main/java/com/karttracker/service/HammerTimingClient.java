package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.model.Lap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * HammerTiming WebSocket client — PLACEHOLDER parser.
 * The frame format below is a guess; replace parseMessage() once a real capture is available.
 * It reports laps only, so pit stops with this source still need to be entered by hand.
 */
@Slf4j
@Component
public class HammerTimingClient extends TimingWebSocketClient {

    @Value("${karttracker.timing.hammertiming.url:}")
    private String defaultUrl;

    @Override protected Lap.TimingSource getSource() { return Lap.TimingSource.HAMMER_TIMING; }
    @Override protected String getDefaultWsUrl()     { return defaultUrl; }

    @Override
    protected FeedResult parseMessage(String message) throws Exception {
        JsonNode root = objectMapper.readTree(message);
        if (!"lap_completed".equalsIgnoreCase(root.path("event").asText())) return FeedResult.laps(List.of());

        String kartNumber = root.path("kart_id").asText();
        int lapNumber = root.path("lap_no").asInt();
        long lapTimeMs = root.path("lap_ms").asLong();
        if (kartNumber.isBlank() || lapNumber <= 0 || lapTimeMs <= 0) return FeedResult.laps(List.of());

        return FeedResult.laps(List.of(
                Lap.builder().kartNumber(kartNumber).lapNumber(lapNumber).lapTimeMs(lapTimeMs).build()));
    }
}
