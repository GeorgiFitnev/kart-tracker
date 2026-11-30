package com.karttracker.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "race_sessions")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RaceSession {

    @Id
    private String id;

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

    @Column(length = 2048)
    private String liveTimingUrl;

    private String city;
    private Double latitude;
    private Double longitude;
    private String timeZone;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant startedAt;
    private Instant finishedAt;

    public enum SessionStatus {
        CREATED,
        ACTIVE,
        FINISHED
    }
}
