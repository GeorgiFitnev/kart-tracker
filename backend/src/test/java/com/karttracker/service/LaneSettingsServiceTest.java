package com.karttracker.service;

import com.karttracker.model.LaneSetting;
import com.karttracker.repository.LaneSettingRepository;
import com.karttracker.repository.LaneKartRepository;
import com.karttracker.repository.PitStopRepository;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.model.RaceSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LaneSettingsServiceTest {

    @Mock
    private LaneSettingRepository laneSettingRepository;

    @Mock
    private LaneKartRepository laneKartRepository;

    @Mock
    private PitStopRepository pitStopRepository;

    @Mock
    private RaceSessionRepository raceSessionRepository;

    @InjectMocks
    private LaneSettingsService laneSettingsService;

    @Test
    void returnsDefaultLaneNamesUntilSettingsAreSaved() {
        when(laneSettingRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of());

        assertEquals(List.of("Blue", "Green", "Red"), laneSettingsService.getLaneNames());
    }

    @Test
    void rejectsDuplicateLaneNamesWithoutReplacingSettings() {
        assertThrows(IllegalArgumentException.class,
                () -> laneSettingsService.replaceLaneNames(List.of("Blue", " blue ")));
    }

    @Test
    void savesAConfigurableSingleLane() {
        when(laneSettingRepository.saveAll(org.mockito.ArgumentMatchers.<LaneSetting>anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertEquals(List.of("Solo"), laneSettingsService.replaceLaneNames(List.of(" Solo ")));
        verify(laneSettingRepository).deleteAllInBatch();
    }

    @Test
    void replacesLaneSettingsOnlyForTheRequestedAccount() {
        when(laneSettingRepository.findByAccountIdOrderBySortOrderAsc("account-1")).thenReturn(List.of());
        when(raceSessionRepository.findAllByOwnerIdOrderByCreatedAtDesc("account-1"))
                .thenReturn(List.of(RaceSession.builder().id("session-1").build()));
        when(laneKartRepository.findBySessionIdIn(List.of("session-1"))).thenReturn(List.of());
        when(pitStopRepository.findBySessionIdIn(List.of("session-1"))).thenReturn(List.of());
        when(laneSettingRepository.saveAll(org.mockito.ArgumentMatchers.<LaneSetting>anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        laneSettingsService.replaceLaneNames("account-1", List.of("Solo"));

        verify(laneSettingRepository).deleteByAccountId("account-1");
        verify(laneSettingRepository, never()).deleteAllInBatch();
    }
}
