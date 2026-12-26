package com.karttracker.repository;

import com.karttracker.model.LaneKart;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LaneKartRepository extends JpaRepository<LaneKart, Long> {

    List<LaneKart> findAllByAvailableTrueOrInBoxTrueOrderByLaneNameAscQueuedAtAscIdAsc();

    List<LaneKart> findBySessionIdAndAvailableTrueOrderByLaneNameAscQueuedAtAscIdAsc(String sessionId);
    List<LaneKart> findBySessionIdAndInBoxTrueOrderByLaneNameAscQueuedAtAscIdAsc(String sessionId);
    List<LaneKart> findBySessionIdAndLaneNameIgnoreCase(String sessionId, String laneName);

    Optional<LaneKart> findByTrackingKey(String trackingKey);
    Optional<LaneKart> findBySessionIdAndTrackingKey(String sessionId, String trackingKey);
    Optional<LaneKart> findByIdAndSessionId(Long id, String sessionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LaneKart> findFirstByLaneNameIgnoreCaseAndAvailableTrueOrderByQueuedAtAscIdAsc(String laneName);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LaneKart> findFirstBySessionIdAndLaneNameIgnoreCaseAndAvailableTrueOrderByQueuedAtAscIdAsc(
            String sessionId, String laneName);
}
