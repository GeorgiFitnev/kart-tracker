package com.karttracker.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "pit_stops")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PitStop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String kartNumber;

    @Column(length = 120)
    private String teamName;

    @Column(nullable = false)
    private String sessionId;

    /** The lap number at which the kart entered the box */
    @Column(nullable = false)
    private Integer entryLapNumber;

    /** Lap number when the kart exited the box (set when kart returns to track) */
    private Integer exitLapNumber;

    /** When pit crew pressed "ENTER BOX" */
    @Column(nullable = false)
    private Instant entryTime;

    /** When pit crew pressed "EXIT BOX" */
    private Instant exitTime;

    /** Free-text notes from the pit crew */
    @Column(length = 500)
    private String notes;

    /** Average lap time (ms) of the N laps before the pit stop */
    private Long prePitAvgMs;

    /** Average lap time (ms) of the N laps after the pit stop */
    private Long postPitAvgMs;

    /** Number of laps used for pre-pit average */
    private Integer prePitLapCount;

    /** Number of laps used for post-pit average */
    private Integer postPitLapCount;

    /** Lane selected for the replacement physical kart assigned at this pit stop */
    @Column(length = 40)
    private String laneName;

    /** Stable internal lane-kart identity assigned to this transponder at this pit stop */
    private Long assignedLaneKartId;

    @Column(length = 120)
    private String assignedLaneKartTeamName;

    @Column(length = 40)
    private String assignedLaneKartTransponderNumber;

    /** Legacy lane-kart tracking key retained for existing sessions */
    @Column(length = 40)
    private String assignedPhysicalKartNumber;

    /** Stable internal identity of the kart returned to the box */
    private Long completedLaneKartId;

    @Column(length = 120)
    private String completedKartTeamName;

    @Column(length = 40)
    private String completedKartTransponderNumber;

    /** Legacy lane-kart tracking key retained for existing sessions */
    @Column(length = 40)
    private String completedPhysicalKartNumber;

    /** Lane the completed physical kart was taken from */
    @Column(length = 40)
    private String completedPhysicalKartLaneName;

    /** Average lap time across the completed physical-kart stint */
    private Long stintAvgLapMs;

    /** Number of laps in the completed physical-kart stint */
    private Integer stintLapCount;
    @Enumerated(EnumType.STRING)
    private AssignedBy assignedBy;

    public enum AssignedBy {
        AUTO_RANDOM,
        MANUAL
    }

    /** Box duration in milliseconds (exitTime - entryTime) */
    public Long getBoxDurationMs() {
        if (entryTime != null && exitTime != null) {
            return exitTime.toEpochMilli() - entryTime.toEpochMilli();
        }
        return null;
    }

    public boolean isOpen() {
        return exitTime == null;
    }
}
