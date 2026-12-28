package com.karttracker.service;

import com.karttracker.model.LaneShare;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LaneShareRepository;
import com.karttracker.repository.RaceSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class LaneShareService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final LaneShareRepository laneShareRepository;
    private final RaceSessionRepository raceSessionRepository;

    @Transactional
    public String createShare(String sessionId, String ownerId) {
        RaceSession session = raceSessionRepository.findByIdAndOwnerId(sessionId, ownerId)
                .filter(item -> item.getStatus() == RaceSession.SessionStatus.ACTIVE)
                .orElseThrow(() -> new IllegalArgumentException("Active session not found"));
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        LaneShare share = laneShareRepository.findById(session.getId())
                .orElseGet(() -> LaneShare.builder().sessionId(session.getId()).build());
        share.setTokenHash(hash(token));
        share.setCreatedAt(Instant.now());
        laneShareRepository.save(share);
        return token;
    }

    @Transactional
    public void revokeShare(String sessionId, String ownerId) {
        if (raceSessionRepository.findByIdAndOwnerId(sessionId, ownerId).isEmpty()) {
            throw new IllegalArgumentException("Session not found");
        }
        laneShareRepository.deleteById(sessionId);
    }

    @Transactional
    public void revokeSessionShare(String sessionId) {
        laneShareRepository.deleteById(sessionId);
    }

    @Transactional(readOnly = true)
    public boolean hasShare(String sessionId, String ownerId) {
        return raceSessionRepository.findByIdAndOwnerId(sessionId, ownerId)
                .filter(session -> session.getStatus() == RaceSession.SessionStatus.ACTIVE)
                .map(session -> laneShareRepository.existsById(sessionId))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public Optional<RaceSession> findActiveSession(String token) {
        if (token == null || token.length() > 100) return Optional.empty();
        return laneShareRepository.findByTokenHash(hash(token))
                .flatMap(share -> raceSessionRepository.findById(share.getSessionId()))
                .filter(session -> session.getStatus() == RaceSession.SessionStatus.ACTIVE);
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
