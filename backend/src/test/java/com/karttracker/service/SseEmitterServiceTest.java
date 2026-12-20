package com.karttracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class SseEmitterServiceTest {

    private final SseEmitterService sseEmitterService = new SseEmitterService(new ObjectMapper());

    @Test
    void broadcastsAreSafeWhenNoClientsAreConnected() {
        Lap lap = Lap.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("8")
                .lapNumber(1)
                .lapTimeMs(120_000L)
                .timestamp(Instant.EPOCH)
                .source(Lap.TimingSource.APEX_TIMING)
                .build();
        PitStop pitStop = PitStop.builder()
                .id(1L)
                .kartNumber("8")
                .entryLapNumber(1)
                .entryTime(Instant.EPOCH)
                .build();

        assertDoesNotThrow(() -> sseEmitterService.broadcastLap("session", lap));
        assertDoesNotThrow(() -> sseEmitterService.broadcastPitEntry("session", pitStop));
    }
}
