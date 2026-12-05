package com.karttracker.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * normalize() cases use real URLs seen in captures. The extractWsUrl() snippets are synthetic:
 * they only prove the search patterns work, not that the real page contains such text.
 */
class ApexUrlResolverTest {

    @Test
    void barePortBecomesFullUrl() {
        assertEquals("wss://live-data.apex-timing.com:8013/", ApexUrlResolver.normalize("8013"));
        assertEquals("wss://live-data.apex-timing.com:8013/", ApexUrlResolver.normalize("  8013 "));
    }

    @Test
    void hostAndPortGetsScheme() {
        assertEquals("wss://live-data.apex-timing.com:8543/", ApexUrlResolver.normalize("live-data.apex-timing.com:8543"));
    }

    @Test
    void fullSocketUrlIsKept() {
        assertEquals("wss://live-data.apex-timing.com:8013/", ApexUrlResolver.normalize("wss://live-data.apex-timing.com:8013/"));
    }

    @Test
    void pageLinkNeedsDownloading() {
        assertTrue(ApexUrlResolver.normalize("https://www.apex-timing.com/live-timing/lemans-karting2/index.html") == null);
    }

    @Test
    void garbageIsRejected() {
        boolean threw = false;
        try { ApexUrlResolver.normalize("hello"); } catch (IllegalArgumentException e) { threw = true; }
        assertTrue(threw);
        threw = false;
        try { ApexUrlResolver.normalize("  "); } catch (IllegalArgumentException e) { threw = true; }
        assertTrue(threw);
    }

    @Test
    void findsPortInVariousForms() {
        assertEquals("wss://live-data.apex-timing.com:8013/",
                ApexUrlResolver.extractWsUrl("var ws = new WebSocket(\"wss://live-data.apex-timing.com:8013/\");").orElseThrow());
        assertEquals("wss://live-data.apex-timing.com:8543/",
                ApexUrlResolver.extractWsUrl("host='live-data.apex-timing.com:8543'").orElseThrow());
        assertEquals("wss://live-data.apex-timing.com:8013/",
                ApexUrlResolver.extractWsUrl("var port = 8013;").orElseThrow());
        assertEquals("wss://live-data.apex-timing.com:8013/",
                ApexUrlResolver.extractWsUrl("{\"port\": \"8013\"}").orElseThrow());
    }

    @Test
    void ignoresUnrelatedText() {
        assertTrue(ApexUrlResolver.extractWsUrl("<p>no socket here, copyright 2012-2026, report 12345</p>").isEmpty());
        assertTrue(ApexUrlResolver.extractWsUrl("ws://example.com:9999/feed").isEmpty());
    }
}
