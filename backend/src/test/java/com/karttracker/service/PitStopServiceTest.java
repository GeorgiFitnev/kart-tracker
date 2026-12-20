package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PitStopServiceTest {

    @Mock
    private PitStopRepository pitStopRepository;

    @Mock
    private LapRepository lapRepository;

    @Mock
    private LapAnalysisService lapAnalysisService;

    @Mock
    private SseEmitterService sseEmitterService;

    @Mock
    private LaneSettingsService laneSettingsService;

    @InjectMocks
    private PitStopService pitStopService;

    @Test
    void liveTimingCanRecordACompetitorKartEnteringTheBox() {
        RaceSession session = RaceSession.builder()
                .id("session")
                .kartNumber("42")
                .build();
        when(pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull("session", "52"))
                .thenReturn(Optional.empty());
        when(lapRepository.findMaxLapNumber("session", "52")).thenReturn(Optional.of(17));
        when(pitStopRepository.save(any(PitStop.class))).thenAnswer(invocation -> {
            PitStop stop = invocation.getArgument(0);
            stop.setId(3L);
            return stop;
        });

        PitStop result = pitStopService.enterBox(session, "52", "Detected from live timing");

        assertEquals("52", result.getKartNumber());
        assertEquals(17, result.getEntryLapNumber());
        verify(lapAnalysisService).computeWindow(result);
        verify(sseEmitterService).broadcastPitEntry("session", result);
    }

    @Test
    void laneAssignmentStoresAverageAndCountForTheCompletedStint() {
        PitStop previousStop = PitStop.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("42")
                .entryLapNumber(5)
                .exitLapNumber(5)
                .entryTime(Instant.parse("2026-01-01T10:00:00Z"))
                .build();
        PitStop currentStop = PitStop.builder()
                .id(2L)
                .sessionId("session")
                .kartNumber("42")
                .entryLapNumber(10)
                .entryTime(Instant.parse("2026-01-01T11:00:00Z"))
                .build();
        List<Lap> stintLaps = List.of(
                Lap.builder().lapTimeMs(1200L).build(),
                Lap.builder().lapTimeMs(1400L).build()
        );

        when(pitStopRepository.findById(2L)).thenReturn(Optional.of(currentStop));
        when(laneSettingsService.requireConfiguredLane("Blue")).thenReturn("Blue");
        when(pitStopRepository.findBySessionIdAndKartNumberOrderByEntryTimeAsc("session", "42"))
                .thenReturn(List.of(previousStop, currentStop));
        when(lapRepository.findStintLaps("session", "42", 5, 10)).thenReturn(stintLaps);
        when(pitStopRepository.save(currentStop)).thenReturn(currentStop);

        PitStop result = pitStopService.assignLane("session", 2L, "Blue");

        assertEquals("Blue", result.getLaneName());
        assertEquals(1300L, result.getStintAvgLapMs());
        assertEquals(2, result.getStintLapCount());
        verify(lapRepository).findStintLaps("session", "42", 5, 10);
    }

    @Test
    void firstPitStopCountsFromTheBeginningOfTheSession() {
        PitStop currentStop = PitStop.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("42")
                .entryLapNumber(3)
                .entryTime(Instant.parse("2026-01-01T11:00:00Z"))
                .build();

        when(pitStopRepository.findById(1L)).thenReturn(Optional.of(currentStop));
        when(laneSettingsService.requireConfiguredLane("Red")).thenReturn("Red");
        when(pitStopRepository.findBySessionIdAndKartNumberOrderByEntryTimeAsc("session", "42"))
                .thenReturn(List.of(currentStop));
        when(lapRepository.findStintLaps("session", "42", 0, 3)).thenReturn(List.of());
        when(pitStopRepository.save(currentStop)).thenReturn(currentStop);

        pitStopService.assignLane("session", 1L, "Red");

        assertEquals("Red", currentStop.getLaneName());
        assertNull(currentStop.getStintAvgLapMs());
        assertEquals(0, currentStop.getStintLapCount());
    }
}
