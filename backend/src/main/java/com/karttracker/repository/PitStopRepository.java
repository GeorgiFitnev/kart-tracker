package com.karttracker.repository;

import com.karttracker.model.PitStop;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PitStopRepository extends JpaRepository<PitStop, Long> {

    List<PitStop> findBySessionIdAndKartNumberOrderByEntryTimeAsc(String sessionId, String kartNumber);

    List<PitStop> findBySessionIdOrderByEntryTimeAsc(String sessionId);

    /** Find the currently open pit stop (kart is in box) */
    Optional<PitStop> findBySessionIdAndKartNumberAndExitTimeIsNull(String sessionId, String kartNumber);

    int countBySessionIdAndKartNumber(String sessionId, String kartNumber);
}
