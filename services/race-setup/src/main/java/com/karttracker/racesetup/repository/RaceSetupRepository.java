package com.karttracker.racesetup.repository;

import com.karttracker.racesetup.model.RaceSetup;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RaceSetupRepository extends JpaRepository<RaceSetup, String> {
}
