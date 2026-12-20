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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LapComparisonServiceTest {

    @Mock
    private LapRepository lapRepository;

    @Mock
    private RaceSessionRepository sessionRepository;

    @Mock
    private ApexTimingClient apexTimingClient;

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
        when(apexTimingClient.teamNameForKart("18")).thenReturn(Optional.of("KLN3"));

        var comparison = lapComparisonService.compare("session", 3);

        assertEquals(64_000L, comparison.referenceAverageLapMs());
        assertEquals(1_000L, comparison.deltaMs());
        assertEquals(3, comparison.competitorsIncluded());
        assertFalse(comparison.ownFastestInCategory());
        assertEquals(List.of("18", "27", "12"),
                comparison.competitors().stream().map(c -> c.kartNumber()).toList());
        assertEquals("KLN3", comparison.competitors().get(0).teamName());
    }

    @Test
    void comparesHammerTimingLapsWhenTheFeedProvidesCategories() {
        RaceSession session = RaceSession.builder()
                .id("session")
                .kartNumber("42")
                .timingSource(Lap.TimingSource.HAMMER_TIMING)
                .build();
        when(sessionRepository.findById("session")).thenReturn(Optional.of(session));
        when(lapRepository.findBySessionIdOrderByLapNumberAsc("session")).thenReturn(List.of(
                lap("42", 8, 65_000, "Pro", Lap.TimingSource.HAMMER_TIMING),
                lap("12", 8, 60_000, "Pro", Lap.TimingSource.HAMMER_TIMING),
                lap("18", 6, 62_000, "Pro", Lap.TimingSource.HAMMER_TIMING)
        ));

        var comparison = lapComparisonService.compare("session", 3);

        assertEquals(61_000L, comparison.referenceAverageLapMs());
        assertEquals(4_000L, comparison.deltaMs());
        assertEquals(2, comparison.competitorsIncluded());
    }

    @Test
    void detectsRedProAndBlueAmateurScheme() {
        RaceSession session = RaceSession.builder()
                .id("session")
                .kartNumber("42")
                .timingSource(Lap.TimingSource.APEX_TIMING)
                .build();
        when(sessionRepository.findById("session")).thenReturn(Optional.of(session));
        when(lapRepository.findBySessionIdOrderByLapNumberAsc("session")).thenReturn(List.of(
                lap("42", 8, 65_000, "notc16711680"),
                lap("12", 8, 60_000, "notc16711680"),
                lap("18", 6, 62_000, "notc16711680"),
                lap("27", 7, 50_000, "notc255")
        ));

        var comparison = lapComparisonService.compare("session", 3);

        assertEquals("PRO", comparison.categoryLabel());
        assertEquals(2, comparison.competitorsIncluded());
    }

    @Test
    void detectsBlueProGoldAndSilverScheme() {
        RaceSession session = RaceSession.builder()
                .id("session")
                .kartNumber("42")
                .timingSource(Lap.TimingSource.APEX_TIMING)
                .build();
        when(sessionRepository.findById("session")).thenReturn(Optional.of(session));
        when(lapRepository.findBySessionIdOrderByLapNumberAsc("session")).thenReturn(List.of(
                lap("42", 8, 65_000, "notc255"),
                lap("12", 8, 60_000, "notc255"),
                lap("18", 6, 62_000, "notc16766720"),
                lap("27", 7, 63_000, "notc12632256")
        ));

        var comparison = lapComparisonService.compare("session", 3);

        assertEquals("PRO", comparison.categoryLabel());
        assertEquals(1, comparison.competitorsIncluded());
    }

    @Test
    void marksOwnKartFastestAgainstEveryKartInItsCategory() {
        RaceSession session = RaceSession.builder()
                .id("session")
                .kartNumber("42")
                .timingSource(Lap.TimingSource.APEX_TIMING)
                .build();
        when(sessionRepository.findById("session")).thenReturn(Optional.of(session));
        when(lapRepository.findBySessionIdOrderByLapNumberAsc("session")).thenReturn(List.of(
                lap("42", 8, 59_000, "notc16711680"),
                lap("12", 8, 60_000, "notc16711680"),
                lap("18", 6, 62_000, "notc16711680"),
                lap("27", 7, 50_000, "notc255")
        ));

        var comparison = lapComparisonService.compare("session", 3);

        assertTrue(comparison.ownFastestInCategory());
    }

    @Test
    void onlyAllowsSupportedReferenceGroupSizes() {
        assertThrows(IllegalArgumentException.class,
                () -> lapComparisonService.compare("session", 4));
    }

    private Lap lap(String kartNumber, int lapNumber, long lapTimeMs, String categoryColor) {
        return lap(kartNumber, lapNumber, lapTimeMs, categoryColor, Lap.TimingSource.APEX_TIMING);
    }

    private Lap lap(
            String kartNumber,
            int lapNumber,
            long lapTimeMs,
            String categoryColor,
            Lap.TimingSource source
    ) {
        return Lap.builder()
                .kartNumber(kartNumber)
                .lapNumber(lapNumber)
                .lapTimeMs(lapTimeMs)
                .timestamp(Instant.parse("2026-01-01T10:00:00Z").plusSeconds(lapNumber))
                .source(source)
                .categoryColor(categoryColor)
                .sessionId("session")
                .build();
    }
}
