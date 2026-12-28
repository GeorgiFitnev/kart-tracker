package com.karttracker.service;

import com.karttracker.model.TimingMessage;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.repository.RaceSetupRepository;
import com.karttracker.repository.TimingMessageRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimingMessageServiceTest {

    @Mock
    private TimingMessageRepository messageRepository;

    @Mock
    private RaceSessionRepository sessionRepository;

    @Mock
    private RaceSetupRepository raceSetupRepository;

    @Mock
    private RaceBlueprintService raceBlueprintService;

    @Mock
    private SseEmitterService sseEmitterService;

    @InjectMocks
    private TimingMessageService timingMessageService;

    @Test
    void storesOnlySelectedKartPenaltiesAndExtractsTheirPenaltyValues() {
        when(messageRepository.existsById(anyString())).thenReturn(false);
        when(messageRepository.save(any(TimingMessage.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        timingMessageService.ingest("session", "22", List.of(
                new ApexFrameParser.TimingComment(
                        "13:38", "red", "22",
                        "Penalización - Tiempo Pit : 02:59 (Vuelta 138) - 1 Vuelta"),
                new ApexFrameParser.TimingComment(
                        "13:40", "red", "23", "Penalty - 2 laps")));

        ArgumentCaptor<TimingMessage> captor = ArgumentCaptor.forClass(TimingMessage.class);
        verify(messageRepository).save(captor.capture());
        TimingMessage saved = captor.getValue();
        assertEquals(TimingMessage.MessageType.PENALTY, saved.getType());
        assertEquals(1, saved.getLapPenaltyCount());
        assertEquals(179, saved.getTimePenaltySeconds());
        assertEquals("22", saved.getKartNumber());
    }

    @Test
    void marksPendingTimePenaltiesServedOnlyAfterMinimumPitTimePlusPenalty() {
        TimingMessage message = TimingMessage.builder()
                .id("message")
                .sessionId("session")
                .type(TimingMessage.MessageType.PENALTY)
                .timePenaltySeconds(30)
                .timePenaltyServed(false)
                .build();
        when(messageRepository.findBySessionIdOrderByCreatedAtDesc("session"))
                .thenReturn(List.of(message));
        when(raceSetupRepository.findById("session")).thenReturn(Optional.empty());
        when(messageRepository.save(message)).thenReturn(message);

        timingMessageService.markTimePenaltiesServedIfMet("session", 164_999L);
        assertEquals(false, message.isTimePenaltyServed());

        timingMessageService.markTimePenaltiesServedIfMet("session", 165_000L);
        assertEquals(true, message.isTimePenaltyServed());
        verify(messageRepository).save(message);
    }

    @Test
    void savesAndBroadcastsTheOfficialStartFromTheProviderComment() {
        RaceSession session = RaceSession.builder().id("session").build();
        when(sessionRepository.findById("session")).thenReturn(Optional.of(session));
        when(messageRepository.existsById(anyString())).thenReturn(false);
        when(messageRepository.save(any(TimingMessage.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        timingMessageService.ingest("session", "22", List.of(
                new ApexFrameParser.TimingComment("9:56", "green", "", "Start")));

        assertEquals(LocalTime.of(9, 56), session.getOfficialStartTime());
        verify(sessionRepository).save(session);
        verify(sseEmitterService).broadcastOfficialRaceStart("session", LocalTime.of(9, 56));
    }
}
