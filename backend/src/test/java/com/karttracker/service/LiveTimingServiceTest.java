package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LiveTimingServiceTest {

    @Mock
    private ApexTimingClient apexTimingClient;

    @Mock
    private HammerTimingClient hammerTimingClient;

    @Mock
    private RaceSessionRepository sessionRepository;

    @InjectMocks
    private LiveTimingService liveTimingService;

    @Test
    void resolvesAndStoresTheLiveTimingFeedUrl() {
        when(sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE)).thenReturn(Optional.empty());
        when(sessionRepository.save(any(RaceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(apexTimingClient.isConnected()).thenReturn(false);

        RaceSession session = liveTimingService.startSession(
                "42",
                "Race — Team #42 · Serres",
                Lap.TimingSource.APEX_TIMING,
                "8013"
        );

        assertEquals("wss://live-data.apex-timing.com:8013/", session.getTimingUrl());
        verify(apexTimingClient).connect("wss://live-data.apex-timing.com:8013/");
    }
}
