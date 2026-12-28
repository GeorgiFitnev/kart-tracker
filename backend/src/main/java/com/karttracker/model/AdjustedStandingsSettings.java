package com.karttracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "adjusted_standings_settings")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdjustedStandingsSettings {

    @Id
    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(name = "pit_cost_mode", nullable = false, length = 20)
    @Builder.Default
    private String pitCostMode = "minimum";

    @Column(name = "pit_cost_override_seconds")
    private Integer pitCostOverrideSeconds;

    @Column(name = "reference_lap_mode", nullable = false, length = 20)
    @Builder.Default
    private String referenceLapMode = "field";

    @Column(name = "manual_reference_lap_ms")
    private Long manualReferenceLapMs;
}
