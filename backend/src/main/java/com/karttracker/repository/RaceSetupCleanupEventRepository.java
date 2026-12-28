package com.karttracker.repository;

import com.karttracker.model.RaceSetupCleanupEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RaceSetupCleanupEventRepository extends JpaRepository<RaceSetupCleanupEvent, String> {

    List<RaceSetupCleanupEvent> findTop100ByProcessedAtIsNullOrderByCreatedAtAsc();
}
