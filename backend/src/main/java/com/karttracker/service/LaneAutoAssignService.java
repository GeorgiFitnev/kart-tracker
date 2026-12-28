package com.karttracker.service;

import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Random;

@Service
@RequiredArgsConstructor
public class LaneAutoAssignService {
    private final PitStopRepository pitStopRepository;
    private final RaceSessionRepository raceSessionRepository;
    private final LaneSettingsService laneSettingsService;
    private final LaneQueueService laneQueueService;
    private final SseEmitterService sseEmitterService;
    private final Random random = new Random();

    @Value("${karttracker.lanes.autoAssignAfterSeconds:30}")
    private long delaySeconds;

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void assignWaitingKarts() {
        for (PitStop stop : pitStopRepository.findByExitTimeIsNull()) {
            if (stop.getAssignedLaneKartId() != null || stop.getAssignedLaneKartTeamName() != null) continue;
            RaceSession session = raceSessionRepository.findById(stop.getSessionId()).orElse(null);
            if (session == null || session.getStatus() != RaceSession.SessionStatus.ACTIVE) continue;
            if (Clock.systemUTC().instant().isBefore(stop.getEntryTime().plusSeconds(delaySeconds))) continue;
            if (session.getOwnerId() == null) continue;
            List<String> lanes = laneSettingsService.getLaneNames(session.getOwnerId());
            if (lanes.isEmpty()) continue;
            String lane = lanes.get(random.nextInt(lanes.size()));
            try {
                var kart = laneQueueService.assignNextKart(stop.getSessionId(), lane);
                stop.setAssignedLaneKartId(kart.id());
                stop.setAssignedLaneKartTeamName(kart.lastTeamName());
                stop.setAssignedLaneKartTransponderNumber(kart.lastTransponderNumber());
            } catch (IllegalStateException e) {
                continue;
            }
            stop.setLaneName(lane);
            stop.setAssignedBy(PitStop.AssignedBy.AUTO_RANDOM);
            pitStopRepository.save(stop);
            sseEmitterService.broadcastLaneUpdate(stop.getSessionId());
        }
    }
}
