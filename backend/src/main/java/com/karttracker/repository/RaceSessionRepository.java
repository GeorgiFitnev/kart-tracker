package com.karttracker.repository;

import com.karttracker.model.RaceSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RaceSessionRepository extends JpaRepository<RaceSession, String> {

    List<RaceSession> findAllByOrderByCreatedAtDesc();

    Optional<RaceSession> findByStatus(RaceSession.SessionStatus status);
    List<RaceSession> findAllByStatus(RaceSession.SessionStatus status);

    List<RaceSession> findAllByOwnerIdOrderByCreatedAtDesc(String ownerId);
    Optional<RaceSession> findByOwnerIdAndStatus(String ownerId, RaceSession.SessionStatus status);
    Optional<RaceSession> findByIdAndOwnerId(String id, String ownerId);
    List<RaceSession> findAllByOwnerIdAndStatus(String ownerId, RaceSession.SessionStatus status);
}
