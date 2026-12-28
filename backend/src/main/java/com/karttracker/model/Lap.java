package com.karttracker.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "laps")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Lap {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String kartNumber;

    @Column(nullable = false)
    private Integer lapNumber;

    /** Raw lap time in milliseconds */
    @Column(nullable = false)
    private Long lapTimeMs;

    @Column(nullable = false)
    private Instant timestamp;

    /** Which timing source provided this lap */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TimingSource source;

    /** Apex Timing CSS class used to mark the kart's category color */
    @Column(length = 64)
    private String categoryColor;

    /** True if this lap was flagged as a pit/box lap */
    @Column(nullable = false)
    @Builder.Default
    private boolean pitLap = false;

    /** True when the short-lap heuristic set pitLap. */
    @Column(nullable = false)
    @Builder.Default
    private boolean pitLapAutoDetected = false;

    /** True when a user explicitly marked or unmarked this lap. */
    @Column(nullable = false)
    @Builder.Default
    private boolean pitLapManuallySet = false;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private PitLapSource pitLapSource;

    /** Session this lap belongs to */
    @Column(nullable = false)
    private String sessionId;

    public enum TimingSource {
        APEX_TIMING,
        HAMMER_TIMING,
        MANUAL
    }

    public enum PitLapSource {
        PROVIDER,
        HEURISTIC,
        MANUAL
    }

    /** Formats lapTimeMs as mm:ss.mmm */
    public String getFormattedLapTime() {
        long ms = lapTimeMs;
        long minutes = ms / 60000;
        long seconds = (ms % 60000) / 1000;
        long millis = ms % 1000;
        return String.format("%d:%02d.%03d", minutes, seconds, millis);
    }
}
