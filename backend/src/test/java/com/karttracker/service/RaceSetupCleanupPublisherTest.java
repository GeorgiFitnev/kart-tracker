package com.karttracker.service;

import com.karttracker.model.RaceSetupCleanupEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

@ExtendWith(MockitoExtension.class)
class RaceSetupCleanupPublisherTest {

    @Mock
    private RaceSetupCleanupOutboxService outboxService;

    @Mock
    private RaceSetupClient raceSetupClient;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    void deletesServiceAndLegacySetupBeforeMarkingTheEventProcessed() {
        RaceSetupCleanupEvent event = new RaceSetupCleanupEvent(
                "event", "session", Instant.parse("2026-01-01T00:00:00Z"));
        when(outboxService.pending()).thenReturn(List.of(event));
        RaceSetupCleanupPublisher publisher = new RaceSetupCleanupPublisher(
                outboxService, raceSetupClient, jdbcTemplate);

        publisher.publishPending();

        verify(raceSetupClient).delete("session");
        verify(jdbcTemplate).update("DELETE FROM race_setups WHERE session_id = ?", "session");
        verify(outboxService).markProcessed("event");
    }

    @Test
    void retainsTheLegacySetupAndRecordsFailureWhenServiceDeletionFails() {
        RaceSetupCleanupEvent event = new RaceSetupCleanupEvent(
                "event", "session", Instant.parse("2026-01-01T00:00:00Z"));
        when(outboxService.pending()).thenReturn(List.of(event));
        doThrow(new IllegalStateException("service unavailable"))
                .when(raceSetupClient).delete("session");
        RaceSetupCleanupPublisher publisher = new RaceSetupCleanupPublisher(
                outboxService, raceSetupClient, jdbcTemplate);

        publisher.publishPending();

        verify(outboxService).recordFailure("event", "service unavailable");
        verify(outboxService, never()).markProcessed("event");
        verifyNoInteractions(jdbcTemplate);
    }
}
