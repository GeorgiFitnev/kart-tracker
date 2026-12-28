package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import com.karttracker.dto.KartPerformanceDto;
import com.karttracker.dto.LaneQueueKartDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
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
    private LaneQueueService laneQueueService;

    @Mock
    private TimingMessageService timingMessageService;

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
        when(lapRepository.findBySessionIdAndKartNumberAndLapNumber("session", "52", 17))
                .thenReturn(Optional.empty());
        when(pitStopRepository.save(any(PitStop.class))).thenAnswer(invocation -> {
            PitStop stop = invocation.getArgument(0);
            stop.setId(3L);
            return stop;
        });

        PitStop result = pitStopService.enterBox(session, "52", "Detected from live timing");

        assertEquals("52", result.getKartNumber());
        assertEquals(17, result.getEntryLapNumber());
        assertNull(result.getCompletedPhysicalKartNumber());
        verify(lapAnalysisService).computeWindow(result);
        verify(sseEmitterService).broadcastPitEntry("session", result);
    }

    @Test
    void enteringTheBoxMarksTheEntryLapAsExcluded() {
        RaceSession session = RaceSession.builder().id("session").kartNumber("42").build();
        Lap entryLap = Lap.builder()
                .sessionId("session")
                .kartNumber("42")
                .lapNumber(17)
                .lapTimeMs(60_000L)
                .build();
        when(pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull("session", "42"))
                .thenReturn(Optional.empty());
        when(lapRepository.findMaxLapNumber("session", "42")).thenReturn(Optional.of(17));
        when(lapRepository.findBySessionIdAndKartNumberAndLapNumber("session", "42", 17))
                .thenReturn(Optional.of(entryLap));
        when(pitStopRepository.save(any(PitStop.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(lapRepository.save(entryLap)).thenReturn(entryLap);

        pitStopService.enterBox(session, "Fuel");

        assertTrue(entryLap.isPitLap());
        verify(lapRepository).save(entryLap);
        verify(sseEmitterService).broadcastLap("session", entryLap);
    }

    @Test
    void livePitExitClosesAnUnassignedTransponderStop() {
        RaceSession session = RaceSession.builder().id("session").kartNumber("42").build();
        PitStop stop = PitStop.builder()
                .id(4L)
                .sessionId("session")
                .kartNumber("52")
                .entryLapNumber(17)
                .entryTime(Instant.parse("2026-01-01T10:00:00Z"))
                .build();
        when(pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull("session", "52"))
                .thenReturn(Optional.of(stop));
        when(lapRepository.findMaxLapNumber("session", "52")).thenReturn(Optional.of(18));

        pitStopService.exitBox(session, "52", null);

        assertNotNull(stop.getExitTime());
        assertEquals(18, stop.getExitLapNumber());
        verify(pitStopRepository).save(stop);
        verifyNoInteractions(laneQueueService);
        verify(timingMessageService, never()).markTimePenaltiesServedIfMet(eq("session"), any());
        verify(sseEmitterService).broadcastPitExit("session", stop);
    }

    @Test
    void pitExitRemovesAnAssignedLaneKartFromTheBoxQueue() {
        RaceSession session = RaceSession.builder().id("session").kartNumber("42").build();
        PitStop stop = PitStop.builder()
                .id(5L)
                .sessionId("session")
                .kartNumber("42")
                .entryLapNumber(17)
                .entryTime(Instant.parse("2026-01-01T10:00:00Z"))
                .assignedLaneKartId(7L)
                .build();
        when(pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull("session", "42"))
                .thenReturn(Optional.of(stop));
        when(lapRepository.findMaxLapNumber("session", "42")).thenReturn(Optional.of(18));

        pitStopService.exitBox(session, "42", null);

        verify(laneQueueService).markKartOnTrack(7L);
        verify(timingMessageService).markTimePenaltiesServedIfMet(eq("session"), any());
    }

    @Test
    void identifiesPitEntryAndFirstLapAfterExitAsPitLaps() {
        when(pitStopRepository.existsForPitLap("session", "42", 5, 4)).thenReturn(true);
        when(pitStopRepository.existsForPitLap("session", "42", 6, 5)).thenReturn(true);

        assertTrue(pitStopService.isPitLap("session", "42", 5));
        assertTrue(pitStopService.isPitLap("session", "42", 6));
    }

    @Test
    void loadsHistoricalPitStopFromPersistedProviderPitLap() {
        Lap historicalPitLap = Lap.builder()
                .id(11L)
                .sessionId("session")
                .kartNumber("42")
                .lapNumber(8)
                .lapTimeMs(180_000L)
                .timestamp(Instant.parse("2026-01-01T10:08:00Z"))
                .pitLap(true)
                .pitLapSource(Lap.PitLapSource.PROVIDER)
                .build();
        when(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc("session", "42"))
                .thenReturn(List.of(historicalPitLap));
        AtomicReference<PitStop> savedStop = new AtomicReference<>();
        when(pitStopRepository.findBySessionIdAndKartNumberOrderByEntryTimeAsc("session", "42"))
                .thenReturn(List.of())
                .thenAnswer(invocation -> List.of(savedStop.get()));
        when(pitStopRepository.save(any(PitStop.class))).thenAnswer(invocation -> {
            savedStop.set(invocation.getArgument(0));
            return savedStop.get();
        });

        pitStopService.getPitStops("session", "42");

        verify(pitStopRepository).save(any(PitStop.class));
        assertEquals(8, savedStop.get().getEntryLapNumber());
        assertEquals(8, savedStop.get().getExitLapNumber());
        assertEquals(savedStop.get().getEntryTime(), savedStop.get().getExitTime());
    }

    @Test
    void latestKartPerformanceUsesOnlyTheLastCompletedStintInEachLaneKartsNewestSession() {
        when(pitStopRepository.findAllBySessionCreatedAtDescending()).thenReturn(List.of(
                stint(1L, "new-session", "team-42", 7L, 60_000L, 10),
                stint(2L, "new-session", "team-8", 7L, 80_000L, 14),
                stint(3L, "new-session", "team-15", 9L, 100_000L, 20),
                stint(4L, "new-session", "team-15", 4L, null, 0),
                stint(5L, "old-session", "team-42", 7L, 200_000L, 30),
                stint(6L, "old-session", "team-15", 4L, 90_000L, 12)
        ));

        List<KartPerformanceDto> performance = pitStopService.getLatestKartPerformance();

        assertEquals(2, performance.size());
        KartPerformanceDto kart7 = performance.stream()
                .filter(item -> item.laneKartId().equals(7L))
                .findFirst()
                .orElseThrow();
        assertEquals(80_000L, kart7.averageLapTimeMs());
        assertEquals(14, kart7.latestStintLapCount());
        KartPerformanceDto kart9 = performance.stream()
                .filter(item -> item.laneKartId().equals(9L))
                .findFirst()
                .orElseThrow();
        assertEquals(100_000L, kart9.averageLapTimeMs());
        assertEquals(20, kart9.latestStintLapCount());
        assertTrue(performance.stream().noneMatch(item -> item.laneKartId().equals(4L)));
    }

    @Test
    void boxEntryStoresTheCompletedStintEvenWhenNoPreviousLaneKartWasAssigned() {
        RaceSession session = RaceSession.builder().id("session").kartNumber("42").build();
        when(pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull("session", "42"))
                .thenReturn(Optional.empty());
        when(lapRepository.findMaxLapNumber("session", "42")).thenReturn(Optional.of(4));
        when(lapRepository.findStintLaps("session", "42", 0, 4)).thenReturn(List.of(
                Lap.builder().lapNumber(1).lapTimeMs(60_000L).build(),
                Lap.builder().lapNumber(2).lapTimeMs(62_000L).build(),
                Lap.builder().lapNumber(3).lapTimeMs(64_000L).build(),
                Lap.builder().lapNumber(4).lapTimeMs(180_000L).build()
        ));
        when(pitStopRepository.save(any(PitStop.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PitStop stop = pitStopService.enterBox(session, "42", "Team 42", "timing");

        assertEquals(62_000L, stop.getStintAvgLapMs());
        assertEquals(3, stop.getStintLapCount());
        assertNull(stop.getCompletedLaneKartId());
    }

    @Test
    void laneAssignmentConsumesTheFirstAvailableUnidentifiedKart() {
        PitStop currentStop = PitStop.builder()
                .id(2L)
                .sessionId("session")
                .kartNumber("42")
                .entryLapNumber(10)
                .entryTime(Instant.parse("2026-01-01T11:00:00Z"))
                .build();

        when(pitStopRepository.findById(2L)).thenReturn(Optional.of(currentStop));
        when(laneQueueService.createInitialReturnedKart("session", "Blue", null, "42"))
                .thenReturn(new LaneQueueKartDto(3L, null, "42", "Blue", true, true, Instant.now()));
        when(laneQueueService.assignNextKart("session", "Blue"))
                .thenReturn(new LaneQueueKartDto(1L, "Team Blue", "7", "Blue", false, true, Instant.now()));
        when(pitStopRepository.save(currentStop)).thenReturn(currentStop);

        PitStop result = pitStopService.assignLane("session", 2L, "Blue");

        assertEquals("Blue", result.getLaneName());
        assertEquals(1L, result.getAssignedLaneKartId());
        assertEquals("Team Blue", result.getAssignedLaneKartTeamName());
        assertEquals("7", result.getAssignedLaneKartTransponderNumber());
        verify(laneQueueService).assignNextKart("session", "Blue");
    }

    @Test
    void firstPitStopAssignsKartWithoutInventingStintPerformance() {
        PitStop currentStop = PitStop.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("42")
                .entryLapNumber(3)
                .entryTime(Instant.parse("2026-01-01T11:00:00Z"))
                .build();

        when(pitStopRepository.findById(1L)).thenReturn(Optional.of(currentStop));
        when(laneQueueService.createInitialReturnedKart("session", "Red", null, "42"))
                .thenReturn(new LaneQueueKartDto(3L, null, "42", "Red", true, true, Instant.now()));
        when(laneQueueService.assignNextKart("session", "Red"))
                .thenReturn(new LaneQueueKartDto(2L, "Team Red", "9", "Red", false, true, Instant.now()));
        when(pitStopRepository.save(currentStop)).thenReturn(currentStop);

        pitStopService.assignLane("session", 1L, "Red");

        assertEquals("Red", currentStop.getLaneName());
        assertNull(currentStop.getStintAvgLapMs());
        assertEquals(2L, currentStop.getAssignedLaneKartId());
    }

    @Test
    void nextPitReturnsAssignedKartAndMeasuresItsCompletedStint() {
        RaceSession session = RaceSession.builder().id("session").kartNumber("team-42").build();
        PitStop previousStop = PitStop.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("team-42")
                .entryLapNumber(5)
                .exitLapNumber(5)
                .entryTime(Instant.parse("2026-01-01T10:00:00Z"))
                .laneName("Blue")
                .assignedLaneKartId(7L)
                .build();
        when(pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull("session", "team-42"))
                .thenReturn(Optional.empty());
        when(pitStopRepository.findFirstBySessionIdAndKartNumberOrderByEntryTimeDesc("session", "team-42"))
                .thenReturn(Optional.of(previousStop));
        when(lapRepository.findMaxLapNumber("session", "team-42")).thenReturn(Optional.of(10));
        when(lapRepository.findStintLaps("session", "team-42", 5, 10)).thenReturn(List.of(
                Lap.builder().lapNumber(8).lapTimeMs(1200L).build(),
                Lap.builder().lapNumber(9).lapTimeMs(1400L).build(),
                Lap.builder().lapNumber(10).lapTimeMs(60_000L).build()
        ));
        when(pitStopRepository.save(any(PitStop.class))).thenAnswer(invocation -> {
            PitStop stop = invocation.getArgument(0);
            stop.setId(2L);
            return stop;
        });

        PitStop result = pitStopService.enterBox(session, "team-42", "Team 42", "Detected from live timing");

        assertEquals(7L, result.getCompletedLaneKartId());
        assertEquals("Team 42", result.getCompletedKartTeamName());
        assertEquals("team-42", result.getCompletedKartTransponderNumber());
        assertEquals("Blue", result.getCompletedPhysicalKartLaneName());
        assertEquals(1300L, result.getStintAvgLapMs());
        assertEquals(2, result.getStintLapCount());
        verify(laneQueueService).returnKart(7L, "Blue", "Team 42", "team-42");
    }

    @Test
    void endingSessionStoresFinalStintAndReturnsAssignedKart() {
        PitStop lastStop = PitStop.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("team-42")
                .entryLapNumber(5)
                .exitLapNumber(5)
                .exitTime(Instant.parse("2026-01-01T10:00:00Z"))
                .laneName("Blue")
                .teamName("Team 42")
                .assignedLaneKartId(7L)
                .build();
        when(pitStopRepository.findBySessionIdOrderByEntryTimeAsc("session")).thenReturn(List.of(lastStop));
        when(lapRepository.findMaxLapNumber("session", "team-42")).thenReturn(Optional.of(7));
        when(lapRepository.findStintLaps("session", "team-42", 5, 7)).thenReturn(List.of(
                Lap.builder().lapTimeMs(1200L).build(),
                Lap.builder().lapTimeMs(1400L).build()
        ));
        when(pitStopRepository.save(lastStop)).thenReturn(lastStop);

        pitStopService.completeSessionKarts("session");

        assertNull(lastStop.getAssignedLaneKartId());
        assertEquals(7L, lastStop.getCompletedLaneKartId());
        assertEquals("Team 42", lastStop.getCompletedKartTeamName());
        assertEquals("team-42", lastStop.getCompletedKartTransponderNumber());
        assertEquals(1300L, lastStop.getStintAvgLapMs());
        assertEquals(2, lastStop.getStintLapCount());
        verify(laneQueueService).returnKart(7L, "Blue", "Team 42", "team-42");
        verify(pitStopRepository).save(lastStop);
    }

    private static PitStop stint(
            Long id, String sessionId, String transponder, Long laneKartId, Long averageLapMs, Integer lapCount) {
        return PitStop.builder()
                .id(id)
                .sessionId(sessionId)
                .kartNumber(transponder)
                .entryLapNumber(10)
                .entryTime(Instant.ofEpochSecond(id))
                .completedLaneKartId(laneKartId)
                .stintAvgLapMs(averageLapMs)
                .stintLapCount(lapCount)
                .build();
    }
}
