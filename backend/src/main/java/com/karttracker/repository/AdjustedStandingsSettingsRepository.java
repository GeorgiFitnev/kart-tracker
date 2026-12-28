package com.karttracker.repository;

import com.karttracker.model.AdjustedStandingsSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdjustedStandingsSettingsRepository
        extends JpaRepository<AdjustedStandingsSettings, String> {
}
