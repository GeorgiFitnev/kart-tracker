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

    Optional<LaneKart> findByTrackingKey(String trackingKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LaneKart> findFirstByLaneNameIgnoreCaseAndAvailableTrueOrderByQueuedAtAscIdAsc(String laneName);
}
