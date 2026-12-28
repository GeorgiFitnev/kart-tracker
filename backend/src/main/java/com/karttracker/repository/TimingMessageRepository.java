package com.karttracker.repository;

import com.karttracker.model.TimingMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TimingMessageRepository extends JpaRepository<TimingMessage, String> {
    List<TimingMessage> findBySessionIdOrderByCreatedAtDesc(String sessionId);
}
