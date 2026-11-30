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
import static org.mockito.Mockito.never;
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
    void storesTheLiveTimingPageWithoutConnectingToThePlaceholderFeed() {
        when(sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE)).thenReturn(Optional.empty());
        when(sessionRepository.save(any(RaceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RaceSession session = liveTimingService.startSession(
                "42",
                "Race — Team #42 · Serres",
                Lap.TimingSource.APEX_TIMING,
                "https://www.apex-timing.com/live-timing/event/",
                "Serres",
                41.08499,
                23.54757,
                "Europe/Athens"
        );

        assertEquals("https://www.apex-timing.com/live-timing/event/", session.getLiveTimingUrl());
        assertEquals(41.08499, session.getLatitude());
        assertEquals("Europe/Athens", session.getTimeZone());
        verify(apexTimingClient, never()).connect();
    }
}
