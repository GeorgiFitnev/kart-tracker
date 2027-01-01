package com.karttracker.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KebBlueprintEligibilityTest {

    @Test
    void onlyMatchesTheKartingEventsBulgariaLiveTimingPage() {
        assertTrue(KebBlueprintEligibility.matches(
                "https://www.apex-timing.com/live-timing/karting-events-bulgaria/"));
        assertTrue(KebBlueprintEligibility.matches(
                "https://www.apex-timing.com/live-timing/karting-events-bulgaria?event=1"));
        assertFalse(KebBlueprintEligibility.matches(
                "https://www.apex-timing.com/live-timing/another-track/"));
        assertFalse(KebBlueprintEligibility.matches(
                "https://live.hammertiming.com/event/123"));
        assertFalse(KebBlueprintEligibility.matches(
                "https://www.apex-timing.com.evil.example/live-timing/karting-events-bulgaria/"));
        assertFalse(KebBlueprintEligibility.matches(
                "wss://live-data.apex-timing.com:8013/"));
    }
}
