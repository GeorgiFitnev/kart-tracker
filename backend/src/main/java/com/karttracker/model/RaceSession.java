package com.karttracker.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalTime;

@Entity
@Table(name = "race_sessions")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RaceSession {

    @Id
    private String id;

    @JsonIgnore
    @Column(name = "owner_id")
    private String ownerId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String kartNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SessionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Lap.TimingSource timingSource;

    @Column(nullable = false)
    private Instant createdAt;

    /** WebSocket URL of the live timing feed (differs per track for Apex Timing) */
    @Column(length = 500)
    private String timingUrl;

    /** Cumulative pit-stop count reported by the live timing source, when available. */
    private Integer reportedPitStopCount;

    @JsonIgnore
    @Column(length = 255)
    private String timingOrigin;

    private Instant startedAt;
    @Column(name = "official_start_time")
    private LocalTime officialStartTime;
    private Instant finishedAt;
    private Instant lastActivityAt;
    @Column(length = 1000)
    private String originalPageUrl;

    public enum SessionStatus {
        CREATED,
        ACTIVE,
        FINISHED
    }
}
