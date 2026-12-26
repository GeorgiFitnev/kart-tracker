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
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Mock
    private PitStopService pitStopService;

    @Mock
    private LaneQueueService laneQueueService;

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

    @Test
    void validatesHammerLinkBeforeReplacingAnActiveSession() {
        String invalidUrl = "https://live.hammertiming.com/kartvolan";
        when(hammerTimingClient.validatePageUrl(invalidUrl))
                .thenThrow(new IllegalArgumentException("session ID is missing"));

        assertThrows(IllegalArgumentException.class, () -> liveTimingService.startSession(
                "42",
                "Race",
                Lap.TimingSource.HAMMER_TIMING,
                invalidUrl
        ));

        verify(sessionRepository, never()).save(any(RaceSession.class));
        verify(apexTimingClient, never()).disconnect();
        verify(hammerTimingClient, never()).disconnect();
    }

    @Test
    void acceptsAndStoresHammerSessionPageUrl() {
        String pageUrl = "https://live.hammertiming.com/kartvolan?session=0500ea49-b7c5-4e87-94e6-1166d6e297fe";
        when(sessionRepository.findByStatus(RaceSession.SessionStatus.ACTIVE)).thenReturn(Optional.empty());
        when(sessionRepository.save(any(RaceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(hammerTimingClient.validatePageUrl(pageUrl)).thenReturn(pageUrl);
        when(hammerTimingClient.isConnected()).thenReturn(false);

        RaceSession session = liveTimingService.startSession(
                "42", "Race", Lap.TimingSource.HAMMER_TIMING, pageUrl);

        assertEquals(pageUrl, session.getTimingUrl());
        verify(hammerTimingClient).connect(pageUrl);
    }

    @Test
    void finishingSessionReturnsAssignedPhysicalKarts() {
        RaceSession session = RaceSession.builder()
                .id("session")
                .status(RaceSession.SessionStatus.ACTIVE)
                .build();
        when(sessionRepository.findById("session")).thenReturn(Optional.of(session));
        when(sessionRepository.save(any(RaceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

        liveTimingService.finishSession("session");

        verify(pitStopService).completeSessionKarts("session");
        assertEquals(RaceSession.SessionStatus.FINISHED, session.getStatus());
    }
}
