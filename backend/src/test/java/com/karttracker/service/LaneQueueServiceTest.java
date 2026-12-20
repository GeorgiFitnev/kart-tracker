package com.karttracker.service;

import com.karttracker.model.LaneKart;
import com.karttracker.repository.LaneKartRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LaneQueueServiceTest {

    @Mock
    private LaneKartRepository laneKartRepository;

    @Mock
    private LaneSettingsService laneSettingsService;

    @InjectMocks
    private LaneQueueService laneQueueService;

    @Test
    void addingKartCreatesAnUnlabelledAvailableLaneEntry() {
        when(laneSettingsService.requireConfiguredLane("Blue")).thenReturn("Blue");
        when(laneKartRepository.save(any(LaneKart.class))).thenAnswer(invocation -> {
            LaneKart kart = invocation.getArgument(0);
            kart.setId(1L);
            return kart;
        });

        var result = laneQueueService.addKart("Blue");

        assertNotNull(result.id());
        assertNull(result.lastTeamName());
        assertNull(result.lastTransponderNumber());
        assertEquals("Blue", result.laneName());
        assertTrue(result.available());
        assertTrue(result.inBox());
        verify(laneKartRepository).save(any(LaneKart.class));
    }

    @Test
    void assigningNextKartRemovesItFromAvailableQueue() {
        LaneKart firstKart = LaneKart.builder()
                .id(1L)
                .trackingKey("lane-kart-1")
                .laneName("Blue")
                .lastTeamName("Team Blue")
                .lastTransponderNumber("7")
                .available(true)
                .inBox(true)
                .queuedAt(Instant.parse("2026-01-01T10:00:00Z"))
                .build();
        when(laneSettingsService.requireConfiguredLane("Blue")).thenReturn("Blue");
        when(laneKartRepository.findFirstByLaneNameIgnoreCaseAndAvailableTrueOrderByQueuedAtAscIdAsc("Blue"))
                .thenReturn(Optional.of(firstKart));
        when(laneKartRepository.save(firstKart)).thenReturn(firstKart);

        var assigned = laneQueueService.assignNextKart("Blue");

        assertEquals("Team Blue", assigned.lastTeamName());
        assertEquals("7", assigned.lastTransponderNumber());
        assertFalse(firstKart.isAvailable());
        assertTrue(firstKart.isInBox());
        verify(laneKartRepository).save(firstKart);
    }

    @Test
    void returnedKartIsRequeuedWithItsLatestDriverAssociation() {
        LaneKart kart = LaneKart.builder()
                .id(1L)
                .trackingKey("lane-kart-1")
                .laneName("Blue")
                .available(false)
                .inBox(false)
                .queuedAt(Instant.parse("2026-01-01T10:00:00Z"))
                .build();
        when(laneKartRepository.findById(1L)).thenReturn(Optional.of(kart));
        when(laneKartRepository.save(kart)).thenReturn(kart);

        laneQueueService.returnKart(1L, "Blue", "Team Blue", "7");

        assertTrue(kart.isAvailable());
        assertTrue(kart.isInBox());
        assertEquals("Blue", kart.getLaneName());
        assertEquals("Team Blue", kart.getLastTeamName());
        assertEquals("7", kart.getLastTransponderNumber());
        verify(laneKartRepository).save(kart);
    }

    @Test
    void pitExitRemovesAssignedKartFromTheInBoxQueue() {
        LaneKart kart = LaneKart.builder()
                .id(1L)
                .trackingKey("lane-kart-1")
                .laneName("Blue")
                .available(false)
                .inBox(true)
                .queuedAt(Instant.parse("2026-01-01T10:00:00Z"))
                .build();
        when(laneKartRepository.findById(1L)).thenReturn(Optional.of(kart));
        when(laneKartRepository.save(kart)).thenReturn(kart);

        laneQueueService.markKartOnTrack(1L);

        assertFalse(kart.isAvailable());
        assertFalse(kart.isInBox());
        verify(laneKartRepository).save(kart);
    }
}
