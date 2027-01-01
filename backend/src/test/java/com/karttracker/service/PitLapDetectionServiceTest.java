package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PitLapDetectionServiceTest {

    @Mock
    private LapRepository lapRepository;

    @Mock
    private SseEmitterService sseEmitterService;

    @Mock
    private PitStopRepository pitStopRepository;

    @InjectMocks
    private PitLapDetectionService detector;

    @BeforeEach
    void enableFallbackForHeuristicFallbackTests() {
        ReflectionTestUtils.setField(detector, "heuristicEnabled", true);
    }

    @Test
    void reconstructsHistoricalPitDurationFromProviderEntryAndExitClocks() {
        Lap pitLap = lap(54, 180_000L);
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(List.of(pitLap));
        when(lapRepository.findBySessionIdAndKartNumberAndLapNumber("session", "8", 54))
                .thenReturn(Optional.of(pitLap));
        when(lapRepository.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(pitStopRepository.findBySessionIdAndKartNumberOrderByEntryTimeAsc("session", "8"))
                .thenReturn(List.of());
        when(pitStopRepository.save(any(PitStop.class))).thenAnswer(invocation -> invocation.getArgument(0));

        detector.reconcileProviderPitRows("session", "8", List.of(new ApexStatisticsParser.PitRow(
                1, 54, List.of(), "00:59:09", "01:01:24", "Driver", 180_000L)));

        var captor = org.mockito.ArgumentCaptor.forClass(PitStop.class);
        verify(pitStopRepository).save(captor.capture());
        assertEquals(135_000L, captor.getValue().getBoxDurationMs());
    }

    @Test
    void upgradesAnExistingHistoricalPitStopWhenProviderClocksRevealItsDuration() {
        Lap pitLap = lap(54, 180_000L);
        PitStop existing = PitStop.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("8")
                .entryLapNumber(54)
                .exitLapNumber(54)
                .entryTime(Instant.parse("2026-01-01T10:00:00Z"))
                .exitTime(Instant.parse("2026-01-01T10:00:00Z"))
                .notes("Detected from timing Pits section")
                .build();
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(List.of(pitLap));
        when(lapRepository.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(pitStopRepository.findBySessionIdAndKartNumberOrderByEntryTimeAsc("session", "8"))
                .thenReturn(List.of(existing));
        when(pitStopRepository.save(existing)).thenReturn(existing);

        detector.reconcileProviderPitRows("session", "8", List.of(new ApexStatisticsParser.PitRow(
                1, 54, List.of(), "00:59:09", "01:01:24", "Driver", 180_000L)));

        assertEquals(135_000L, existing.getBoxDurationMs());
        verify(pitStopRepository).save(existing);
    }

    @Test
    void detectsTeamEightPitLapsThatAreAtLeastTenPercentShorterThanNearbyLaps() {
        List<Lap> laps = sampleLaps();
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(laps);
        when(lapRepository.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));

        detector.detectPitLaps("session", "8");

        Lap lap18 = laps.get(3);
        Lap lap37 = laps.get(22);
        assertTrue(lap18.isPitLap());
        assertTrue(lap18.isPitLapAutoDetected());
        assertTrue(lap37.isPitLap());
        assertTrue(lap37.isPitLapAutoDetected());
        assertFalse(laps.get(4).isPitLap());
        verify(lapRepository).save(lap18);
        verify(lapRepository).save(lap37);
        verify(sseEmitterService).broadcastLap("session", lap18);
        verify(sseEmitterService).broadcastLap("session", lap37);
    }

    @Test
    void respectsManuallyUnmarkedLapsAndDoesNotFlagOrdinaryFastLaps() {
        List<Lap> laps = sampleLaps();
        Lap manuallyUnmarked = laps.get(3);
        manuallyUnmarked.setPitLapManuallySet(true);
        laps.get(9).setLapTimeMs(100_000L);
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(laps);
        when(lapRepository.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));

        detector.detectPitLaps("session", "8");

        assertFalse(manuallyUnmarked.isPitLap());
        assertFalse(laps.get(9).isPitLap());
        assertTrue(laps.get(22).isPitLap());
    }

    @Test
    void detectsLapsOverTwoMinutesThatAreOutliersAgainstNearbyLaps() {
        List<Lap> laps = List.of(
                lap(1, 45_000),
                lap(2, 46_000),
                lap(3, 120_000),
                lap(4, 44_000),
                lap(5, 45_000),
                lap(6, 46_000),
                lap(7, 120_001),
                lap(8, 44_000),
                lap(9, 45_000));
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(laps);
        when(lapRepository.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));

        detector.detectPitLaps("session", "8");

        assertFalse(laps.get(2).isPitLap());
        Lap pitLap = laps.get(6);
        assertTrue(pitLap.isPitLap());
        assertTrue(pitLap.isPitLapAutoDetected());
        verify(lapRepository).save(pitLap);
        verify(sseEmitterService).broadcastLap("session", pitLap);
    }

    @Test
    void doesNotFlagTwoMinuteLapWhenItMatchesTheTrackPace() {
        List<Lap> laps = List.of(
                lap(1, 140_000),
                lap(2, 142_000),
                lap(3, 143_000),
                lap(4, 141_000),
                lap(5, 140_000));
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(laps);

        detector.detectPitLaps("session", "8");

        assertFalse(laps.get(2).isPitLap());
    }

    @Test
    void clearsPreviouslyAutoDetectedLapsWhenTheyMatchTrackPace() {
        List<Lap> laps = List.of(
                lap(1, 140_000),
                lap(2, 142_000),
                lap(3, 143_000),
                lap(4, 141_000),
                lap(5, 140_000));
        laps.forEach(lap -> {
            lap.setPitLap(true);
            lap.setPitLapAutoDetected(true);
        });
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(laps);
        when(lapRepository.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));

        detector.detectPitLaps("session", "8");

        assertTrue(laps.stream().noneMatch(Lap::isPitLap));
    }

    @Test
    void autoDetectedPitLapsAreNotUsedAsReferencePace() {
        List<Lap> laps = List.of(
                lap(1, 45_000),
                lap(2, 46_000),
                lap(3, 500_000),
                lap(4, 44_000),
                lap(5, 45_000),
                lap(6, 46_000),
                lap(7, 44_000),
                lap(8, 45_000),
                lap(9, 46_000));
        laps.get(2).setPitLap(true);
        laps.get(2).setPitLapAutoDetected(true);
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(laps);

        detector.detectPitLaps("session", "8");

        assertTrue(laps.get(2).isPitLap());
        assertTrue(laps.get(2).isPitLapAutoDetected());
    }

    @Test
    void respectsManualUnmarkForLapsOverTwoMinutes() {
        List<Lap> laps = List.of(
                lap(1, 45_000),
                lap(2, 46_000),
                lap(3, 150_000),
                lap(4, 44_000),
                lap(5, 45_000));
        Lap manuallyUnmarked = laps.get(2);
        manuallyUnmarked.setPitLapManuallySet(true);
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(laps);

        detector.detectPitLaps("session", "8");

        assertFalse(manuallyUnmarked.isPitLap());
    }

    private static List<Lap> sampleLaps() {
        long[] times = {
                139_135, 138_691, 140_758, 121_906, 145_087, 143_470, 141_897,
                140_003, 139_972, 139_855, 141_294, 139_677, 140_141, 139_676,
                139_158, 140_069, 139_917, 139_571, 139_498, 139_186, 139_622,
                140_751, 122_381, 141_466, 139_451, 140_200
        };
        List<Lap> laps = new ArrayList<>();
        for (int index = 0; index < times.length; index++) {
            laps.add(Lap.builder()
                    .id((long) index + 1)
                    .sessionId("session")
                    .kartNumber("8")
                    .lapNumber(index + 15)
                    .lapTimeMs(times[index] * 3 / 5)
                    .timestamp(Instant.ofEpochSecond(index))
                    .source(Lap.TimingSource.APEX_TIMING)
                    .build());
        }
        return laps;
    }

    private static Lap lap(int lapNumber, long lapTimeMs) {
        return Lap.builder()
                .id((long) lapNumber)
                .sessionId("session")
                .kartNumber("8")
                .lapNumber(lapNumber)
                .lapTimeMs(lapTimeMs)
                .timestamp(Instant.ofEpochSecond(lapNumber))
                .source(Lap.TimingSource.APEX_TIMING)
                .build();
    }
}
