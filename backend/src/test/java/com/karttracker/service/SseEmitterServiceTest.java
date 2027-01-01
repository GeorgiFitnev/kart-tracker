package com.karttracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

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
        assertDoesNotThrow(() -> sseEmitterService.broadcastCompetitorLap("session", lap));
        assertDoesNotThrow(() -> sseEmitterService.broadcastFieldState(
                "session",
                List.of(new FieldStateService.FieldParticipant(
                        "8", "Team 8", null, "no8", 1, 0, false, null, List.of()))));
        assertDoesNotThrow(() -> sseEmitterService.broadcastPitEntry("session", pitStop));
    }

    @Test
    @SuppressWarnings("unchecked")
    void adjustedStandingsUpdatesAreCoalescedWithinTwoSeconds() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        Map<String, List<SseEmitter>> emitters =
                (Map<String, List<SseEmitter>>) ReflectionTestUtils.getField(
                        sseEmitterService, "sessionEmitters");
        emitters.put("session", new CopyOnWriteArrayList<>(List.of(emitter)));

        for (int index = 0; index < 10; index++) {
            sseEmitterService.requestAdjustedStandingsUpdate("session");
        }

        verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
    }
}
