package com.karttracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "race_setups")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RaceSetup {

    @Id
    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(nullable = false)
    private Integer durationHours;

    @Column(nullable = false)
    private String blueprintId;

    @Lob
    @Column(nullable = false)
    private String categoryOverridesJson;

    @Column
    private String trackId;
}
