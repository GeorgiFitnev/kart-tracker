package com.karttracker.service;

import com.karttracker.model.RaceSession;
import com.karttracker.repository.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class DataCleanupService {
    private final LapRepository lapRepository;
    private final PitStopRepository pitStopRepository;
    private final LaneKartRepository laneKartRepository;
    private final RaceSetupCleanupOutboxService raceSetupCleanupOutboxService;
    private final RaceSessionRepository raceSessionRepository;
    private final Clock clock;

    @Value("${karttracker.cleanup.enabled:true}")
    private boolean enabled;
    @Value("${karttracker.cleanup.protect-active-hours:12}")
    private long protectActiveHours;

    private Instant lastRun;
    private Map<String, Integer> lastCounts = Map.of();

    @Autowired
    public DataCleanupService(LapRepository lapRepository, PitStopRepository pitStopRepository,
                              LaneKartRepository laneKartRepository,
                              RaceSetupCleanupOutboxService raceSetupCleanupOutboxService,
                              RaceSessionRepository raceSessionRepository) {
        this(lapRepository, pitStopRepository, laneKartRepository, raceSetupCleanupOutboxService,
                raceSessionRepository, Clock.systemUTC());
    }

    public DataCleanupService(LapRepository lapRepository, PitStopRepository pitStopRepository,
                              LaneKartRepository laneKartRepository,
                              RaceSetupCleanupOutboxService raceSetupCleanupOutboxService,
                              RaceSessionRepository raceSessionRepository, Clock clock) {
        this.lapRepository = lapRepository;
        this.pitStopRepository = pitStopRepository;
        this.laneKartRepository = laneKartRepository;
        this.raceSetupCleanupOutboxService = raceSetupCleanupOutboxService;
        this.raceSessionRepository = raceSessionRepository;
        this.clock = clock;
    }

    @Scheduled(cron = "${karttracker.cleanup.cron:0 0 3 * * WED}",
            zone = "${karttracker.cleanup.zone:Europe/Sofia}")
    public void scheduledRun() {
        if (enabled) run(false);
    }

    @Transactional
    public Map<String, Integer> run(boolean dryRun) {
        Instant cutoff = Instant.now(clock).minus(protectActiveHours, ChronoUnit.HOURS);
        List<RaceSession> deletable = raceSessionRepository.findAll().stream()
                .filter(s -> s.getStatus() != RaceSession.SessionStatus.ACTIVE
                        || s.getLastActivityAt() == null
                        || s.getLastActivityAt().isBefore(cutoff))
                .toList();
        Map<String, Integer> counts = Map.of(
                "sessions", deletable.size(),
                "laps", deletable.stream().map(s -> lapRepository.findBySessionIdOrderByLapNumberAsc(s.getId()).size()).mapToInt(i -> i).sum(),
                "pitStops", deletable.stream().map(s -> pitStopRepository.findBySessionIdOrderByEntryTimeAsc(s.getId()).size()).mapToInt(i -> i).sum());
        if (!dryRun) {
            for (RaceSession s : deletable) {
                lapRepository.findBySessionIdOrderByLapNumberAsc(s.getId()).forEach(lapRepository::delete);
                pitStopRepository.findBySessionIdOrderByEntryTimeAsc(s.getId()).forEach(pitStopRepository::delete);
                laneKartRepository.findBySessionIdAndAvailableTrueOrderByLaneNameAscQueuedAtAscIdAsc(s.getId()).forEach(laneKartRepository::delete);
                laneKartRepository.findBySessionIdAndInBoxTrueOrderByLaneNameAscQueuedAtAscIdAsc(s.getId()).forEach(laneKartRepository::delete);
                raceSetupCleanupOutboxService.enqueue(s.getId());
                raceSessionRepository.delete(s);
            }
            lastRun = Instant.now(clock);
            lastCounts = counts;
        }
        log.info("Cleanup {}: {}", dryRun ? "dry-run" : "completed", counts);
        return counts;
    }

    public Map<String, Object> status() {
        return Map.of("lastRun", lastRun == null ? "" : lastRun.toString(),
                "lastCounts", lastCounts,
                "enabled", enabled);
    }
}
