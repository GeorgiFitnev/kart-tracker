package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.RaceSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LapComparisonServiceTest {

    @Mock
    private LapRepository lapRepository;

    @Mock
    private RaceSessionRepository sessionRepository;

    @InjectMocks
    private LapComparisonService lapComparisonService;

    @Test
    void comparesOwnLastLapToFastestLatestLapsInTheSameCategory() {
        RaceSession session = RaceSession.builder()
                .id("session")
                .kartNumber("42")
                .timingSource(Lap.TimingSource.APEX_TIMING)
                .build();
        when(sessionRepository.findById("session")).thenReturn(Optional.of(session));
        when(lapRepository.findBySessionIdOrderByLapNumberAsc("session")).thenReturn(List.of(
                lap("42", 8, 65_000, "no8"),
                lap("12", 8, 60_000, "no8"),
                lap("12", 9, 67_000, "no8"),
                lap("18", 6, 62_000, "no8"),
                lap("27", 7, 63_000, "no8"),
                lap("31", 9, 50_000, "no16")
        ));

        var comparison = lapComparisonService.compare("session", 3);

        assertEquals(64_000L, comparison.referenceAverageLapMs());
        assertEquals(1_000L, comparison.deltaMs());
        assertEquals(3, comparison.competitorsIncluded());
        assertEquals(List.of("18", "27", "12"),
                comparison.competitors().stream().map(c -> c.kartNumber()).toList());
    }

    @Test
    void onlyAllowsSupportedReferenceGroupSizes() {
        assertThrows(IllegalArgumentException.class,
                () -> lapComparisonService.compare("session", 4));
    }

    private Lap lap(String kartNumber, int lapNumber, long lapTimeMs, String categoryColor) {
        return Lap.builder()
                .kartNumber(kartNumber)
                .lapNumber(lapNumber)
                .lapTimeMs(lapTimeMs)
                .timestamp(Instant.parse("2026-01-01T10:00:00Z").plusSeconds(lapNumber))
                .source(Lap.TimingSource.APEX_TIMING)
                .categoryColor(categoryColor)
                .sessionId("session")
                .build();
    }
}
