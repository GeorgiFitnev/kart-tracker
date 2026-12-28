package com.karttracker.repository;

import com.karttracker.model.Lap;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

@Repository
public interface LapRepository extends JpaRepository<Lap, Long> {

    List<Lap> findBySessionIdAndKartNumberOrderByLapNumberAsc(String sessionId, String kartNumber);

    List<Lap> findBySessionIdOrderByLapNumberAsc(String sessionId);

    @Query("""
        SELECT l FROM Lap l
        WHERE l.sessionId = :sessionId
          AND l.timestamp >= :from
          AND l.timestamp <= :to
          AND l.pitLap = false
        ORDER BY l.timestamp DESC
        """)
    List<Lap> findRecentCleanLaps(
            @Param("sessionId") String sessionId,
            @Param("from") Instant from,
            @Param("to") Instant to
    );

    Optional<Lap> findBySessionIdAndKartNumberAndLapNumber(String sessionId, String kartNumber, int lapNumber);

    /** Get N laps before a given lap number (exclusive), ordered desc to get closest laps first */
    @Query("""
        SELECT l FROM Lap l
        WHERE l.sessionId = :sessionId
          AND l.kartNumber = :kartNumber
          AND l.lapNumber < :lapNumber
          AND l.pitLap = false
        ORDER BY l.lapNumber DESC
        """)
    List<Lap> findPrePitLaps(
            @Param("sessionId") String sessionId,
            @Param("kartNumber") String kartNumber,
            @Param("lapNumber") int lapNumber,
            Pageable pageable
    );

    /** Get N laps after a given lap number (exclusive), ordered asc */
    @Query("""
        SELECT l FROM Lap l
        WHERE l.sessionId = :sessionId
          AND l.kartNumber = :kartNumber
          AND l.lapNumber > :lapNumber
          AND l.pitLap = false
        ORDER BY l.lapNumber ASC
        """)
    List<Lap> findPostPitLaps(
            @Param("sessionId") String sessionId,
            @Param("kartNumber") String kartNumber,
            @Param("lapNumber") int lapNumber,
            Pageable pageable
    );

    @Query("""
        SELECT l FROM Lap l
        WHERE l.sessionId = :sessionId
          AND l.kartNumber = :kartNumber
          AND l.lapNumber > :afterLap
          AND l.lapNumber <= :throughLap
          AND l.pitLap = false
        ORDER BY l.lapNumber ASC
        """)
    List<Lap> findStintLaps(
            @Param("sessionId") String sessionId,
            @Param("kartNumber") String kartNumber,
            @Param("afterLap") int afterLap,
            @Param("throughLap") int throughLap
    );

    @Query("SELECT MAX(l.lapNumber) FROM Lap l WHERE l.sessionId = :sessionId AND l.kartNumber = :kartNumber")
    Optional<Integer> findMaxLapNumber(@Param("sessionId") String sessionId, @Param("kartNumber") String kartNumber);

    boolean existsBySessionIdAndKartNumberAndLapNumber(String sessionId, String kartNumber, int lapNumber);
}
