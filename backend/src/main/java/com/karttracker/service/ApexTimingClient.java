package com.karttracker.service;

import com.karttracker.model.Lap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Apex Timing live socket, e.g. wss://live-data.apex-timing.com:8013/ (one port per track).
 * The URL is entered per session in the app. See {@link ApexFrameParser} for the protocol.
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

    private final ApexFrameParser parser = new ApexFrameParser();

    @Override protected Lap.TimingSource getSource() { return Lap.TimingSource.APEX_TIMING; }
    @Override protected String getDefaultWsUrl()     { return defaultUrl; }
    @Override protected String getOrigin()           { return ORIGIN; }
    @Override protected String getInitMessage()      { return initMessage; }
    @Override protected void onConnected()           { parser.reset(); }

    @Override
    protected List<Lap> parseMessage(String message) {
        return parser.parse(message).stream()
                .map(p -> Lap.builder()
                        .kartNumber(p.kartNumber())
                        .lapNumber(p.lapNumber())
                        .lapTimeMs(p.lapTimeMs())
                        .build())
                .toList();
    }
}
