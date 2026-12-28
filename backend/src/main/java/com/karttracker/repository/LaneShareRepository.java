package com.karttracker.repository;

import com.karttracker.model.LaneShare;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LaneShareRepository extends JpaRepository<LaneShare, String> {
    Optional<LaneShare> findByTokenHash(String tokenHash);
}
