package com.karttracker.controller;

import com.karttracker.model.Lap;
import com.karttracker.model.TimingMessage;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.LapComparisonService;
import com.karttracker.service.LiveTimingService;
import com.karttracker.service.PitStopService;
import com.karttracker.service.PitLapDetectionService;
import com.karttracker.service.SseEmitterService;
import com.karttracker.service.TimingMessageService;
import com.karttracker.service.FieldStateService;
import com.karttracker.repository.AccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimingControllerTest {

    @Mock
    private LapRepository lapRepository;

    @Mock
    private SseEmitterService sseEmitterService;

    @Mock
    private LiveTimingService liveTimingService;

    @Mock
    private LapComparisonService lapComparisonService;

    @Mock
    private PitStopService pitStopService;

    @Mock
    private PitLapDetectionService pitLapDetectionService;

    @Mock
    private RaceSessionRepository raceSessionRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TimingMessageService timingMessageService;

    @Mock
    private FieldStateService fieldStateService;

    @InjectMocks
    private TimingController timingController;

    @Test
    void loadingSelectedKartLapsRunsPitLapDetection() {
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(java.util.List.of(lap()));
        when(raceSessionRepository.findByIdAndOwnerId("session", "owner"))
                .thenReturn(Optional.of(com.karttracker.model.RaceSession.builder().id("session").build()));

        var response = timingController.getLaps("session", "8", "owner");

        assertEquals(1, response.getBody().size());
        verify(pitLapDetectionService).detectPitLaps("session", "8");
    }

    @Test
    void timingMessagesAreReturnedOnlyForTheOwningAccount() {
        TimingMessage message = TimingMessage.builder()
                .id("message")
                .sessionId("session")
                .text("Penalty")
                .build();
        when(raceSessionRepository.findByIdAndOwnerId("session", "owner"))
                .thenReturn(Optional.of(com.karttracker.model.RaceSession.builder().id("session").build()));
        when(timingMessageService.getMessages("session")).thenReturn(java.util.List.of(message));

        var response = timingController.getTimingMessages("session", "owner");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(java.util.List.of(message), response.getBody());
    }

    @Test
    void timingMessagesForAnotherAccountAreNotFound() {
        var response = timingController.getTimingMessages("session", "other-owner");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        verify(timingMessageService, never()).getMessages("session");
    }

    @Test
    void fieldStateIsOnlyReturnedToAnAccountThatCanReadTheSession() {
        when(raceSessionRepository.findByIdAndOwnerId("session", "owner"))
                .thenReturn(Optional.of(com.karttracker.model.RaceSession.builder().id("session").build()));
        when(fieldStateService.getField("session")).thenReturn(java.util.List.of());

        var response = timingController.getFieldState("session", "owner");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(fieldStateService).getField("session");
        assertEquals(HttpStatus.NOT_FOUND,
                timingController.getFieldState("session", "other-owner").getStatusCode());
    }

    @Test
    void markingLapAsPitUpdatesItAndBroadcastsTheChangedLap() {
        Lap lap = lap();
        when(lapRepository.findById(18L)).thenReturn(Optional.of(lap));
        when(lapRepository.save(lap)).thenReturn(lap);
        when(raceSessionRepository.findByIdAndOwnerId("session", "owner"))
                .thenReturn(Optional.of(com.karttracker.model.RaceSession.builder().id("session").build()));

        var response = timingController.setLapPitFlag(
                "session", 18L, new TimingController.PitLapRequest(true), "owner");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(lap.isPitLap());
        assertTrue(lap.isPitLapManuallySet());
        verify(sseEmitterService).broadcastLap("session", lap);
    }

    @Test
    void manualMarkTakesOwnershipOfAnAlreadyAutoDetectedPitLap() {
        Lap lap = lap();
        lap.setPitLap(true);
        lap.setPitLapAutoDetected(true);
        when(lapRepository.findById(18L)).thenReturn(Optional.of(lap));
        when(lapRepository.save(lap)).thenReturn(lap);
        when(raceSessionRepository.findByIdAndOwnerId("session", "owner"))
                .thenReturn(Optional.of(com.karttracker.model.RaceSession.builder().id("session").build()));

        var response = timingController.setLapPitFlag(
                "session", 18L, new TimingController.PitLapRequest(true), "owner");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(lap.isPitLap());
        assertFalse(lap.isPitLapAutoDetected());
        assertTrue(lap.isPitLapManuallySet());
        verify(lapRepository).save(lap);
    }

    @Test
    void lapFromAnotherSessionCannotBeChanged() {
        Lap lap = lap();

        var response = timingController.setLapPitFlag(
                "different-session", 18L, new TimingController.PitLapRequest(true), "owner");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertFalse(lap.isPitLap());
        verify(lapRepository, never()).save(lap);
        verify(sseEmitterService, never()).broadcastLap("session", lap);
    }

    private static Lap lap() {
        return Lap.builder()
                .id(18L)
                .sessionId("session")
                .kartNumber("8")
                .lapNumber(18)
                .lapTimeMs(121_906L)
                .timestamp(Instant.EPOCH)
                .source(Lap.TimingSource.APEX_TIMING)
                .build();
    }
}
