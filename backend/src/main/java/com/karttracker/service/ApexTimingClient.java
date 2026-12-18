package com.karttracker.service;

import com.karttracker.model.Lap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Apex Timing live socket, e.g. wss://live-data.apex-timing.com:8013/ (one port per track).
 * The URL is entered per session in the app. See {@link ApexFrameParser} for the protocol.
 * Pit entries and exits come from the feed itself, so no manual input is needed.
 */
@Slf4j
@Component
public class ApexTimingClient extends TimingWebSocketClient {

    private static final String ORIGIN = "https://www.apex-timing.com";

    @Value("${karttracker.timing.apextiming.url:}")
    private String defaultUrl;

    /** Only needed if the server turns out to wait for a client message after connecting. */
    @Value("${karttracker.timing.apextiming.init-message:}")
    private String initMessage;

    private final ApexFrameParser parser;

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

    @Override
    protected FeedResult parseMessage(String message) {
        ApexFrameParser.Result result = parser.parseFrame(message);
        List<Lap> laps = result.laps().stream()
                .map(p -> Lap.builder()
                        .kartNumber(p.kartNumber())
                        .lapNumber(p.lapNumber())
                        .lapTimeMs(p.lapTimeMs())
                        .categoryColor(p.categoryColor())
                        .build())
                .toList();
        List<PitSignal> pit = result.pitEvents().stream()
                .map(e -> new PitSignal(e.kartNumber(), e.entering()))
                .toList();
        return new FeedResult(laps, pit);
    }
}
