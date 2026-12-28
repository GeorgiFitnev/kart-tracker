package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.model.Lap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Scope;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;

import java.util.List;

/**
 * HammerTiming live-feed client. The user supplies the public live session page URL.
 */
@Slf4j
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class HammerTimingClient extends TimingWebSocketClient {

    @Value("${karttracker.timing.hammertiming.url:}")
    private String defaultUrl;

    private final HammerTimingParser parser = new HammerTimingParser();
    private volatile String hammerSessionId;

    @Override protected Lap.TimingSource getSource() { return Lap.TimingSource.HAMMER_TIMING; }
    @Override protected String getDefaultWsUrl()     { return defaultUrl; }
    @Override protected String getInitMessage() {
        return hammerSessionId == null
                ? null
                : objectMapper.createObjectNode()
                        .put("type", "subscribe")
                        .put("topic", "session:" + hammerSessionId)
                        .toString();
    }
    @Override protected String getKeepAliveMessage() { return "{\"type\":\"ping\"}"; }
    @Override protected void onConnected() { parser.reset(); }

    public String validatePageUrl(String url) {
        String pageUrl = url == null || url.isBlank() ? defaultUrl : url.trim();
        if (pageUrl == null || pageUrl.isBlank()) {
            throw new IllegalArgumentException("Enter a HammerTiming live session link");
        }
        HammerTimingUrlResolver.resolve(pageUrl);
        return pageUrl;
    }

    @Override
    public void connect(String url) {
        String pageUrl = validatePageUrl(url);
        HammerTimingUrlResolver.Connection connection = HammerTimingUrlResolver.resolve(pageUrl);
        hammerSessionId = connection.sessionId();
        super.connect(connection.webSocketUrl());
    }

    @Override
    protected FeedResult parseMessage(String message) throws Exception {
        JsonNode messageNode = objectMapper.readTree(message);
        HammerTimingParser.Result result = parser.parse(messageNode);
        List<Lap> laps = result.laps().stream()
                .map(parsed -> Lap.builder()
                        .kartNumber(parsed.kartNumber())
                        .lapNumber(parsed.lapNumber())
                        .lapTimeMs(parsed.lapTimeMs())
                        .categoryColor(parsed.category())
                        .build())
                .toList();
        List<PitSignal> pitSignals = result.pitEvents().stream()
                .map(event -> new PitSignal(event.kartNumber(), event.entering()))
                .toList();
        return new FeedResult(
                laps,
                pitSignals,
                List.of(),
                List.of(),
                result.fieldParticipants(),
                result.fullFieldSnapshot());
    }
}
