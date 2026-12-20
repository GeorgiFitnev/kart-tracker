package com.karttracker.service;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * normalize() cases use real URLs seen in captures. Extraction cases cover the socket formats
 * found in Apex Timing pages and their configuration scripts.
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
    void derivesTrackConfigScriptFromPageLink() {
        assertEquals(
                URI.create("https://www.apex-timing.com/live-timing/kartingmuret/javascript/config.js"),
                ApexUrlResolver.configScriptUri(URI.create(
                        "https://www.apex-timing.com/live-timing/kartingmuret/?session=live")));
        assertEquals(
                URI.create("https://www.apex-timing.com/live-timing/kartingmuret/javascript/config.js"),
                ApexUrlResolver.configScriptUri(URI.create(
                        "https://www.apex-timing.com/live-timing/kartingmuret")));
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
    void findsConfigPortInTrackConfigurationScript() {
        assertEquals("wss://live-data.apex-timing.com:10053/",
                ApexUrlResolver.extractWsUrl("var configPort = 10050;").orElseThrow());
    }

    @Test
    void derivesOriginFromApexLiveTimingPage() {
        assertEquals("https://live.apex-timing.com",
                ApexUrlResolver.pageOrigin("https://live.apex-timing.com/kln").orElseThrow());
        assertTrue(ApexUrlResolver.pageOrigin("wss://live-data.apex-timing.com:10053/").isEmpty());
    }

    @Test
    void ignoresUnrelatedText() {
        assertTrue(ApexUrlResolver.extractWsUrl("<p>no socket here, copyright 2012-2026, report 12345</p>").isEmpty());
        assertTrue(ApexUrlResolver.extractWsUrl("ws://example.com:9999/feed").isEmpty());
    }
}
