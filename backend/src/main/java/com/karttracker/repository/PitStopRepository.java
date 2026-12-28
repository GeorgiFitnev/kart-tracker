package com.karttracker.repository;

import com.karttracker.model.PitStop;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PitStopRepository extends JpaRepository<PitStop, Long> {

    List<PitStop> findBySessionIdAndKartNumberOrderByEntryTimeAsc(String sessionId, String kartNumber);

    Optional<PitStop> findFirstBySessionIdAndKartNumberOrderByEntryTimeDesc(String sessionId, String kartNumber);

    List<PitStop> findBySessionIdOrderByEntryTimeAsc(String sessionId);
    Optional<PitStop> findByIdAndSessionId(Long id, String sessionId);
    List<PitStop> findBySessionIdIn(List<String> sessionIds);

    @Query("""
        SELECT p
        FROM PitStop p, RaceSession s
        WHERE s.id = p.sessionId
        ORDER BY s.createdAt DESC, p.entryTime ASC
        """)
    List<PitStop> findAllBySessionCreatedAtDescending();

    /** Find the currently open pit stop (kart is in box) */
    Optional<PitStop> findBySessionIdAndKartNumberAndExitTimeIsNull(String sessionId, String kartNumber);
    List<PitStop> findByExitTimeIsNull();

    @Query("""
        SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END
        FROM PitStop p
        WHERE p.sessionId = :sessionId
          AND p.kartNumber = :kartNumber
          AND (p.entryLapNumber = :lapNumber OR p.exitLapNumber = :previousLapNumber)
        """)
    boolean existsForPitLap(
            @Param("sessionId") String sessionId,
            @Param("kartNumber") String kartNumber,
            @Param("lapNumber") int lapNumber,
            @Param("previousLapNumber") int previousLapNumber
    );

    int countBySessionIdAndKartNumber(String sessionId, String kartNumber);
}
