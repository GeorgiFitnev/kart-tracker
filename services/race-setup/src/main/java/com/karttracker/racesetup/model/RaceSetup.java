package com.karttracker.racesetup.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

@Entity
@Table(name = "race_setups")
public class RaceSetup {

    @Id
    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(name = "duration_hours", nullable = false)
    private Integer durationHours;

    @Column(name = "blueprint_id", nullable = false)
    private String blueprintId;

    @Lob
    @Column(name = "category_overrides_json", nullable = false)
    private String categoryOverridesJson;

    @Column(name = "track_id")
    private String trackId;

    protected RaceSetup() { }

    public RaceSetup(
            String sessionId,
            Integer durationHours,
            String blueprintId,
            String categoryOverridesJson,
            String trackId
    ) {
        this.sessionId = sessionId;
        this.durationHours = durationHours;
        this.blueprintId = blueprintId;
        this.categoryOverridesJson = categoryOverridesJson;
        this.trackId = trackId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public Integer getDurationHours() {
        return durationHours;
    }

    public void setDurationHours(Integer durationHours) {
        this.durationHours = durationHours;
    }

    public String getBlueprintId() {
        return blueprintId;
    }

    public void setBlueprintId(String blueprintId) {
        this.blueprintId = blueprintId;
    }

    public String getCategoryOverridesJson() {
        return categoryOverridesJson;
    }

    public void setCategoryOverridesJson(String categoryOverridesJson) {
        this.categoryOverridesJson = categoryOverridesJson;
    }

    public String getTrackId() {
        return trackId;
    }

    public void setTrackId(String trackId) {
        this.trackId = trackId;
    }
}
