package com.karttracker.service;

import com.karttracker.model.RaceSetupCleanupEvent;
import com.karttracker.repository.RaceSetupCleanupEventRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class RaceSetupCleanupOutboxService {

    private final RaceSetupCleanupEventRepository repository;
    private final Clock clock;

    @Autowired
    public RaceSetupCleanupOutboxService(RaceSetupCleanupEventRepository repository) {
        this(repository, Clock.systemUTC());
    }

    RaceSetupCleanupOutboxService(RaceSetupCleanupEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public void enqueue(String sessionId) {
        repository.save(new RaceSetupCleanupEvent(
                UUID.randomUUID().toString(), sessionId, Instant.now(clock)));
    }

    @Transactional(readOnly = true)
    public List<RaceSetupCleanupEvent> pending() {
        return repository.findTop100ByProcessedAtIsNullOrderByCreatedAtAsc();
    }

    @Transactional
    public void markProcessed(String eventId) {
        RaceSetupCleanupEvent event = repository.findById(eventId)
                .orElseThrow(() -> new IllegalStateException("Race setup cleanup event was not found"));
        event.markProcessed(Instant.now(clock));
        repository.save(event);
    }

    @Transactional
    public void recordFailure(String eventId, String error) {
        RaceSetupCleanupEvent event = repository.findById(eventId)
                .orElseThrow(() -> new IllegalStateException("Race setup cleanup event was not found"));
        event.recordFailure(error);
        repository.save(event);
    }
}
