package com.karttracker.service;

import com.karttracker.dto.LaneQueueKartDto;
import com.karttracker.model.LaneKart;
import com.karttracker.repository.LaneKartRepository;
import com.karttracker.repository.RaceSessionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LaneQueueService {

    private final LaneKartRepository laneKartRepository;
    private final LaneSettingsService laneSettingsService;

    @Autowired(required = false)
    private RaceSessionRepository raceSessionRepository;

    @Transactional(readOnly = true)
    public List<LaneQueueKartDto> getQueueKarts(String sessionId) {
        java.util.LinkedHashMap<Long, LaneKart> karts = new java.util.LinkedHashMap<>();
        laneKartRepository.findBySessionIdAndAvailableTrueOrderByLaneNameAscQueuedAtAscIdAsc(sessionId)
                .forEach(kart -> karts.put(kart.getId(), kart));
        laneKartRepository.findBySessionIdAndInBoxTrueOrderByLaneNameAscQueuedAtAscIdAsc(sessionId)
                .forEach(kart -> karts.put(kart.getId(), kart));
        return karts.values().stream().sorted(
                java.util.Comparator.comparing(LaneKart::getLaneName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(LaneKart::getQueuedAt).thenComparing(LaneKart::getId))
                .map(LaneQueueService::toDto).toList();
    }

    @Transactional
    public LaneQueueKartDto addKart(String sessionId, String requestedLane) {
        String accountId = accountIdForSession(sessionId);
        String laneName = requireConfiguredLane(requestedLane, accountId);
        LaneKart kart = LaneKart.builder()
                .trackingKey(UUID.randomUUID().toString())
                .sessionId(sessionId)
                .accountId(accountId)
                .laneName(laneName)
                .available(true)
                .inBox(false)
                .queuedAt(Instant.now())
                .build();
        return toDto(laneKartRepository.save(kart));
    }

    @Transactional
    public LaneQueueKartDto assignNextKart(String sessionId, String requestedLane) {
        String laneName = requireConfiguredLane(requestedLane, accountIdForSession(sessionId));
        LaneKart kart = laneKartRepository
                .findFirstBySessionIdAndLaneNameIgnoreCaseAndAvailableTrueOrderByQueuedAtAscIdAsc(
                        sessionId, laneName)
                .orElseThrow(() -> new IllegalStateException("No available karts in " + laneName));
        kart.setAvailable(false);
        kart.setInBox(true);
        return toDto(laneKartRepository.save(kart));
    }

    @Transactional
    public LaneQueueKartDto createInitialReturnedKart(
            String sessionId, String requestedLane, String teamName, String transponderNumber) {
        String accountId = accountIdForSession(sessionId);
        String laneName = requireConfiguredLane(requestedLane, accountId);
        LaneKart kart = LaneKart.builder()
                .trackingKey(UUID.randomUUID().toString())
                .sessionId(sessionId)
                .accountId(accountId)
                .laneName(laneName)
                .lastTeamName(teamName)
                .lastTransponderNumber(transponderNumber)
                .available(true)
                .inBox(true)
                .queuedAt(Instant.now())
                .build();
        laneKartRepository.save(kart);
        return toDto(kart);
    }

    @Transactional
    public void resetForSession(String sessionId) {
        laneKartRepository.findBySessionIdAndAvailableTrueOrderByLaneNameAscQueuedAtAscIdAsc(sessionId)
                .forEach(laneKartRepository::delete);
        laneKartRepository.findBySessionIdAndInBoxTrueOrderByLaneNameAscQueuedAtAscIdAsc(sessionId)
                .forEach(laneKartRepository::delete);
    }

    @Transactional
    public void resetForSession(String sessionId, int kartsPerLine) {
        resetForSession(sessionId);
        String accountId = accountIdForSession(sessionId);
        int count = Math.max(0, Math.min(20, kartsPerLine));
        List<String> lanes = laneSettingsService.getLaneNames(accountId);
        for (String lane : lanes) {
            for (int i = 0; i < count; i++) {
                laneKartRepository.save(LaneKart.builder()
                        .trackingKey(UUID.randomUUID().toString())
                        .sessionId(sessionId)
                        .accountId(accountId)
                        .laneName(lane)
                        .available(true)
                        .inBox(false)
                        .queuedAt(Instant.now())
                        .build());
            }
        }
    }

    @Transactional(readOnly = true)
    public List<LaneQueueKartDto> getQueueKarts() {
        return laneKartRepository.findAllByAvailableTrueOrInBoxTrueOrderByLaneNameAscQueuedAtAscIdAsc().stream()
                .map(LaneQueueService::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LaneQueueKartDto> getQueueKartsForAccount(String accountId, String sessionId) {
        if (sessionId != null) return getQueueKarts(sessionId);
        return laneKartRepository.findAccountQueue(accountId).stream()
                .map(LaneQueueService::toDto)
                .toList();
    }

    @Transactional
    public LaneQueueKartDto addKartForAccount(String accountId, String sessionId, String requestedLane) {
        String laneName = laneSettingsService.requireConfiguredLane(requestedLane, accountId);
        LaneKart kart = LaneKart.builder()
                .trackingKey(UUID.randomUUID().toString())
                .sessionId(sessionId)
                .accountId(accountId)
                .laneName(laneName)
                .available(true)
                .inBox(sessionId == null)
                .queuedAt(Instant.now())
                .build();
        return toDto(laneKartRepository.save(kart));
    }

    @Transactional
    public LaneQueueKartDto addKart(String requestedLane) {
        String laneName = laneSettingsService.requireConfiguredLane(requestedLane);

        LaneKart kart = LaneKart.builder()
                .trackingKey(UUID.randomUUID().toString())
                .laneName(laneName)
                .available(true)
                .inBox(true)
                .queuedAt(Instant.now())
                .build();
        return toDto(laneKartRepository.save(kart));
    }

    @Transactional
    public LaneQueueKartDto assignNextKart(String requestedLane) {
        String laneName = laneSettingsService.requireConfiguredLane(requestedLane);
        LaneKart kart = laneKartRepository
                .findFirstByLaneNameIgnoreCaseAndAvailableTrueOrderByQueuedAtAscIdAsc(laneName)
                .orElseThrow(() -> new IllegalStateException("No available karts in " + laneName));
        kart.setAvailable(false);
        kart.setInBox(true);
        return toDto(laneKartRepository.save(kart));
    }

    @Transactional
    public void markKartOnTrack(Long laneKartId) {
        LaneKart kart = laneKartRepository.findById(laneKartId)
                .orElseThrow(() -> new IllegalStateException("Lane kart was not found"));
        if (kart.isAvailable() || !kart.isInBox()) {
            throw new IllegalStateException("Lane kart is not assigned in the box");
        }
        kart.setInBox(false);
        laneKartRepository.save(kart);
    }

    @Transactional
    public LaneQueueKartDto returnKart(
            Long laneKartId, String laneName, String teamName, String transponderNumber) {
        LaneKart kart = laneKartRepository.findById(laneKartId)
                .orElseThrow(() -> new IllegalStateException("Lane kart was not found"));
        if (kart.isAvailable()) {
            throw new IllegalStateException("Lane kart is already available");
        }
        kart.setLaneName(laneName);
        kart.setLastTeamName(teamName);
        kart.setLastTransponderNumber(transponderNumber);
        kart.setAvailable(true);
        kart.setInBox(true);
        kart.setQueuedAt(Instant.now());
        return toDto(laneKartRepository.save(kart));
    }

    @Transactional
    public void markKartOnTrack(String trackingKey) {
        LaneKart kart = laneKartRepository.findByTrackingKey(trackingKey)
                .orElseThrow(() -> new IllegalStateException("Lane kart was not found"));
        if (kart.isAvailable() || !kart.isInBox()) {
            throw new IllegalStateException("Lane kart is not assigned in the box");
        }
        kart.setInBox(false);
        laneKartRepository.save(kart);
    }

    @Transactional
    public void returnKart(String trackingKey, String laneName) {
        LaneKart kart = laneKartRepository.findByTrackingKey(trackingKey)
                .orElseThrow(() -> new IllegalStateException("Lane kart was not found"));
        if (kart.isAvailable()) {
            throw new IllegalStateException("Lane kart is already available");
        }
        kart.setLaneName(laneName);
        kart.setAvailable(true);
        kart.setInBox(true);
        kart.setQueuedAt(Instant.now());
        laneKartRepository.save(kart);
    }

    @Transactional(readOnly = true)
    public Optional<Long> findLaneKartId(String trackingKey) {
        return laneKartRepository.findByTrackingKey(trackingKey).map(LaneKart::getId);
    }

    @Transactional
    public void removeAvailableKart(Long id) {
        LaneKart kart = laneKartRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Physical kart was not found"));
        if (!kart.isAvailable()) {
            throw new IllegalStateException("A kart assigned to a transponder cannot be removed");
        }
        laneKartRepository.delete(kart);
    }

    @Transactional
    public void removeAvailableKart(Long id, String accountId, String sessionId) {
        LaneKart kart = sessionId == null
                ? laneKartRepository.findByIdAndAccountIdAndSessionIdIsNull(id, accountId)
                        .orElseThrow(() -> new IllegalArgumentException("Physical kart was not found"))
                : laneKartRepository.findByIdAndSessionId(id, sessionId)
                        .filter(candidate -> candidate.getAccountId() == null
                                || accountId.equals(candidate.getAccountId()))
                        .orElseThrow(() -> new IllegalArgumentException("Physical kart was not found"));
        if (!kart.isAvailable()) {
            throw new IllegalStateException("A kart assigned to a transponder cannot be removed");
        }
        laneKartRepository.delete(kart);
    }

    @Transactional
    public void removeAvailableKartFromSession(Long id, String sessionId) {
        LaneKart kart = laneKartRepository.findByIdAndSessionId(id, sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Physical kart was not found"));
        if (!kart.isAvailable()) {
            throw new IllegalStateException("A kart assigned to a transponder cannot be removed");
        }
        laneKartRepository.delete(kart);
    }

    private String accountIdForSession(String sessionId) {
        if (raceSessionRepository == null || sessionId == null) return null;
        return raceSessionRepository.findById(sessionId).map(session -> session.getOwnerId()).orElse(null);
    }

    private String requireConfiguredLane(String requestedLane, String accountId) {
        return accountId == null
                ? laneSettingsService.requireConfiguredLane(requestedLane)
                : laneSettingsService.requireConfiguredLane(requestedLane, accountId);
    }
    private static LaneQueueKartDto toDto(LaneKart kart) {
        return new LaneQueueKartDto(
                kart.getId(), kart.getLastTeamName(), kart.getLastTransponderNumber(), kart.getLaneName(),
                kart.isAvailable(), kart.isInBox(), kart.getQueuedAt());
    }
}
