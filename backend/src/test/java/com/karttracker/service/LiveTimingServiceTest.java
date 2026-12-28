package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.repository.AccountRepository;
import com.karttracker.model.Account;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@ExtendWith(MockitoExtension.class)
class LiveTimingServiceTest {

    @Mock
    private ApexTimingClient apexTimingClient;

    @Mock
    private HammerTimingClient hammerTimingClient;

    @Mock
    private RaceSessionRepository sessionRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private PitStopService pitStopService;

    @Mock
    private LaneQueueService laneQueueService;

    @Mock
    private LaneShareService laneShareService;

    @Mock
    private SseEmitterService sseEmitterService;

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
    void startingASessionOnlyFinishesThatOwnersPreviousSession() {
        RaceSession ownersSession = RaceSession.builder()
                .id("owners-session")
                .ownerId("owner-1")
                .status(RaceSession.SessionStatus.ACTIVE)
                .build();
        when(sessionRepository.findAllByOwnerIdAndStatus(
                "owner-1", RaceSession.SessionStatus.ACTIVE)).thenReturn(java.util.List.of(ownersSession));
        when(accountRepository.findByIdForUpdate("owner-1"))
                .thenReturn(Optional.of(Account.builder().id("owner-1").build()));
        when(sessionRepository.save(any(RaceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RaceSession started = liveTimingService.startSession(
                "owner-1", "42", "Race", Lap.TimingSource.MANUAL, null);

        assertEquals(RaceSession.SessionStatus.FINISHED, ownersSession.getStatus());
        assertEquals("owner-1", started.getOwnerId());
        assertNotEquals(ownersSession.getId(), started.getId());
        verify(sessionRepository).save(ownersSession);
        verify(laneShareService).revokeSessionShare(ownersSession.getId());
        verify(sseEmitterService).broadcastLaneClosed(ownersSession.getId());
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
        verify(laneShareService).revokeSessionShare("session");
        verify(sseEmitterService).broadcastLaneClosed("session");
        assertEquals(RaceSession.SessionStatus.FINISHED, session.getStatus());
    }
}
