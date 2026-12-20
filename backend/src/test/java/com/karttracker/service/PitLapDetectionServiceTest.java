package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.repository.LapRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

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

    @InjectMocks
    private PitLapDetectionService detector;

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
        laps.get(9).setLapTimeMs(130_000L);
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "8"))
                .thenReturn(laps);
        when(lapRepository.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));

        detector.detectPitLaps("session", "8");

        assertFalse(manuallyUnmarked.isPitLap());
        assertFalse(laps.get(9).isPitLap());
        assertTrue(laps.get(22).isPitLap());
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
                    .lapTimeMs(times[index])
                    .timestamp(Instant.ofEpochSecond(index))
                    .source(Lap.TimingSource.APEX_TIMING)
                    .build());
        }
        return laps;
    }
}
