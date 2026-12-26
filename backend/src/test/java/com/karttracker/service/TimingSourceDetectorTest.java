package com.karttracker.service;

import com.karttracker.model.Lap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TimingSourceDetectorTest {

    @Test
    void detectsApexPageAndWebSocketLinks() {
        assertEquals(Lap.TimingSource.APEX_TIMING,
                TimingSourceDetector.detect("https://www.apex-timing.com/live-timing/track/"));
        assertEquals(Lap.TimingSource.APEX_TIMING,
                TimingSourceDetector.detect("wss://live-data.apex-timing.com:8013/"));
    }

    @Test
    void detectsHammerPageLink() {
        assertEquals(Lap.TimingSource.HAMMER_TIMING,
                TimingSourceDetector.detect(
                        "https://live.hammertiming.com/kartvolan?session=0500ea49-b7c5-4e87-94e6-1166d6e297fe"));
    }

    @Test
    void rejectsUnsupportedAndBarePortLinks() {
        assertThrows(IllegalArgumentException.class,
                () -> TimingSourceDetector.detect("https://example.com/live"));
        assertThrows(IllegalArgumentException.class,
                () -> TimingSourceDetector.detect("8013"));
    }
}
