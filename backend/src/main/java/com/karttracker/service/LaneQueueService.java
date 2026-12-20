package com.karttracker.service;

import com.karttracker.dto.LaneQueueKartDto;
import com.karttracker.model.LaneKart;
import com.karttracker.repository.LaneKartRepository;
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

    @Transactional(readOnly = true)
    public List<LaneQueueKartDto> getQueueKarts() {
        return laneKartRepository.findAllByAvailableTrueOrInBoxTrueOrderByLaneNameAscQueuedAtAscIdAsc().stream()
                .map(LaneQueueService::toDto)
                .toList();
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

    private static LaneQueueKartDto toDto(LaneKart kart) {
        return new LaneQueueKartDto(
                kart.getId(), kart.getLastTeamName(), kart.getLastTransponderNumber(), kart.getLaneName(),
                kart.isAvailable(), kart.isInBox(), kart.getQueuedAt());
    }
}
