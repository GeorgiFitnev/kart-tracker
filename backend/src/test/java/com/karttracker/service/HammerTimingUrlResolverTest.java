package com.karttracker.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HammerTimingUrlResolverTest {

    private static final String SESSION_ID = "0500ea49-b7c5-4e87-94e6-1166d6e297fe";

    @Test
    void resolvesPublicPageToTrackWebSocketAndSessionSubscription() {
        var connection = HammerTimingUrlResolver.resolve(
                "https://live.hammertiming.com/kartvolan?session=" + SESSION_ID);

        assertEquals("wss://liveapi.hammertiming.com/kartvolan/ws", connection.webSocketUrl());
        assertEquals(SESSION_ID, connection.sessionId());
    }

    @Test
    void acceptsTrailingSlashAndOtherQueryParameters() {
        var connection = HammerTimingUrlResolver.resolve(
                "https://live.hammertiming.com/kartvolan/?view=live&session=" + SESSION_ID);

        assertEquals("wss://liveapi.hammertiming.com/kartvolan/ws", connection.webSocketUrl());
        assertEquals(SESSION_ID, connection.sessionId());
    }

    @Test
    void rejectsMissingOrInvalidSessionId() {
        assertThrows(IllegalArgumentException.class,
                () -> HammerTimingUrlResolver.resolve("https://live.hammertiming.com/kartvolan"));
        assertThrows(IllegalArgumentException.class,
                () -> HammerTimingUrlResolver.resolve(
                        "https://live.hammertiming.com/kartvolan?session=not-a-uuid"));
    }

    @Test
    void rejectsNonHammerHostsAndMultipleTrackSegments() {
        assertThrows(IllegalArgumentException.class,
                () -> HammerTimingUrlResolver.resolve(
                        "https://example.com/kartvolan?session=" + SESSION_ID));
        assertThrows(IllegalArgumentException.class,
                () -> HammerTimingUrlResolver.resolve(
                        "https://live.hammertiming.com/kartvolan/extra?session=" + SESSION_ID));
    }
}
