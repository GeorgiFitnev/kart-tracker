package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FieldStateServiceTest {

    @Test
    void fullSnapshotReplacesProviderStateAndDropsStaleRecentLaps() {
        LapRepository laps = mock(LapRepository.class);
        PitStopRepository pitStops = mock(PitStopRepository.class);
        when(laps.findRecentCleanLaps(any(), any(), any())).thenReturn(List.of());
        when(pitStops.findBySessionIdOrderByEntryTimeAsc("session")).thenReturn(List.of());
        FieldStateService service = new FieldStateService(laps, pitStops);
        Instant observedAt = Instant.now();
        service.applyProviderUpdates("session", List.of(new FieldStateService.ParticipantUpdate(
                "51", "Old team", "PRO", "red", 30, 5, true)), true, observedAt);
        service.recordLap("session", Lap.builder()
                .kartNumber("51")
                .lapNumber(30)
                .lapTimeMs(60_000L)
                .timestamp(observedAt.minusSeconds(10))
                .build());

        service.applyProviderUpdates("session", List.of(new FieldStateService.ParticipantUpdate(
                "51", null, null, null, 0, 2, false)), true, observedAt.plusSeconds(1));

        FieldStateService.FieldParticipant participant = service.getField("session").get(0);
        assertNull(participant.teamName());
        assertNull(participant.category());
        assertNull(participant.categoryColor());
        assertEquals(0, participant.laps());
        assertEquals(2, participant.stopsMade());
        assertFalse(participant.inPit());
        assertNull(participant.pitStartedAt());
        assertTrue(participant.recentCleanLaps().isEmpty());
    }

    @Test
    void fullSnapshotRestoresPersistedPitHistoryWhenProviderOmitsStopCount() {
        LapRepository laps = mock(LapRepository.class);
        PitStopRepository pitStops = mock(PitStopRepository.class);
        Instant entryTime = Instant.now().minusSeconds(45);
        when(laps.findRecentCleanLaps(any(), any(), any())).thenReturn(List.of());
        when(pitStops.findBySessionIdOrderByEntryTimeAsc("session")).thenReturn(List.of(
                PitStop.builder().kartNumber("51").entryTime(entryTime.minusSeconds(600))
                        .exitTime(entryTime.minusSeconds(500)).build(),
                PitStop.builder().kartNumber("51").entryTime(entryTime).build()));
        FieldStateService service = new FieldStateService(laps, pitStops);

        service.applyProviderUpdates("session", List.of(new FieldStateService.ParticipantUpdate(
                "51", "Team 51", "PRO", null, 18, 1, true)), true, Instant.now());

        FieldStateService.FieldParticipant participant = service.getField("session").get(0);
        assertEquals(2, participant.stopsMade());
        assertTrue(participant.inPit());
        assertEquals(entryTime, participant.pitStartedAt());
    }

    @Test
    void deltasKeepExistingIdentityAndNeverMoveCountersBackwards() {
        LapRepository laps = mock(LapRepository.class);
        PitStopRepository pitStops = mock(PitStopRepository.class);
        FieldStateService service = new FieldStateService(laps, pitStops);
        Instant observedAt = Instant.now();
        service.applyProviderUpdates("session", List.of(new FieldStateService.ParticipantUpdate(
                "51", "Team 51", "PRO", null, 12, 2, false)), true, observedAt);

        service.applyProviderUpdates("session", List.of(new FieldStateService.ParticipantUpdate(
                "51", null, null, null, 11, 1, null)), false, observedAt.plusSeconds(1));

        FieldStateService.FieldParticipant participant = service.getField("session").get(0);
        assertEquals("Team 51", participant.teamName());
        assertEquals("PRO", participant.category());
        assertEquals(12, participant.laps());
        assertEquals(2, participant.stopsMade());
    }
}
