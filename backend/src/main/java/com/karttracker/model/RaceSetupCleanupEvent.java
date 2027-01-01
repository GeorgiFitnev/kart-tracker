package com.karttracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "race_setup_cleanup_outbox", indexes = {
        @Index(name = "idx_race_setup_cleanup_pending", columnList = "processed_at, created_at")
})
public class RaceSetupCleanupEvent {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @Column(name = "session_id", nullable = false, length = 255)
    private String sessionId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    protected RaceSetupCleanupEvent() { }

    public RaceSetupCleanupEvent(String id, String sessionId, Instant createdAt) {
        this.id = id;
        this.sessionId = sessionId;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getSessionId() {
        return sessionId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    public void markProcessed(Instant when) {
        processedAt = when;
        lastError = null;
    }

    public void recordFailure(String error) {
        attemptCount++;
        lastError = error == null ? "Unknown race setup deletion error" : error.substring(0, Math.min(error.length(), 1000));
    }
}
