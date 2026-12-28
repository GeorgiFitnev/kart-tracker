package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LapAnalysisServiceTest {

    @Test
    void excludesOutLapAndComparesTheNextFiveCleanLaps() {
        LapRepository lapRepository = mock(LapRepository.class);
        PitStopRepository pitStopRepository = mock(PitStopRepository.class);
        LapAnalysisService service = new LapAnalysisService(lapRepository, pitStopRepository);
        ReflectionTestUtils.setField(service, "prePitWindow", 5);
        ReflectionTestUtils.setField(service, "postPitWindow", 5);
        ReflectionTestUtils.setField(service, "postPitSkip", 1);
        PitStop pitStop = PitStop.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("42")
                .entryLapNumber(5)
                .exitLapNumber(5)
                .build();
        when(lapRepository.findPrePitLaps(any(), any(), anyInt(), any(Pageable.class)))
                .thenReturn(new ArrayList<>());
        when(lapRepository.findBySessionIdAndKartNumberAndLapNumber("session", "42", 5))
                .thenReturn(Optional.empty());
        when(lapRepository.findPostPitLaps("session", "42", 5, PageRequest.of(0, 6)))
                .thenReturn(List.of(cleanLap(6), cleanLap(7), cleanLap(8), cleanLap(9), cleanLap(10), cleanLap(11)));
        when(pitStopRepository.save(pitStop)).thenReturn(pitStop);

        var result = service.computeWindow(pitStop);

        assertEquals(List.of(7, 8, 9, 10, 11),
                result.getPostPitLaps().stream().map(lap -> lap.getLapNumber()).toList());
        verify(lapRepository).findPostPitLaps("session", "42", 5, PageRequest.of(0, 6));
    }

    private static Lap cleanLap(int lapNumber) {
        return Lap.builder()
                .sessionId("session")
                .kartNumber("42")
                .lapNumber(lapNumber)
                .lapTimeMs(60_000L)
                .build();
    }
}
