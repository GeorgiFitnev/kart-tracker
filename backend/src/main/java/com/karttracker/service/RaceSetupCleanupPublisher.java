package com.karttracker.service;

import com.karttracker.model.RaceSetupCleanupEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class RaceSetupCleanupPublisher {

    private final RaceSetupCleanupOutboxService outboxService;
    private final RaceSetupClient raceSetupClient;
    private final JdbcTemplate jdbcTemplate;

    public RaceSetupCleanupPublisher(
            RaceSetupCleanupOutboxService outboxService,
            RaceSetupClient raceSetupClient,
            JdbcTemplate jdbcTemplate
    ) {
        this.outboxService = outboxService;
        this.raceSetupClient = raceSetupClient;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Scheduled(fixedDelayString = "${karttracker.services.race-setup.cleanup-poll-interval-ms:30000}")
    public void publishPending() {
        for (RaceSetupCleanupEvent event : outboxService.pending()) {
            publish(event);
        }
    }

    private void publish(RaceSetupCleanupEvent event) {
        try {
            raceSetupClient.delete(event.getSessionId());
        } catch (IllegalStateException exception) {
            outboxService.recordFailure(event.getId(), exception.getMessage());
            log.warn("Could not delete race setup for session {}; retrying later: {}",
                    event.getSessionId(), exception.getMessage());
            return;
        }

        jdbcTemplate.update("DELETE FROM race_setups WHERE session_id = ?", event.getSessionId());
        outboxService.markProcessed(event.getId());
    }
}
