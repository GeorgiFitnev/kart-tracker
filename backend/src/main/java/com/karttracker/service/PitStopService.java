package com.karttracker.service;

import com.karttracker.dto.LapWindowDto;
import com.karttracker.dto.KartPerformanceDto;
import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PitStopService {

    private final PitStopRepository pitStopRepository;
    private final LapRepository lapRepository;
    private final LapAnalysisService lapAnalysisService;
    private final SseEmitterService sseEmitterService;
    private final LaneQueueService laneQueueService;
    private final TimingMessageService timingMessageService;

    /**
     * Called when pit crew presses "ENTER BOX".
     * Records the current lap number and timestamp.
     */
    @Transactional
    public PitStop enterBox(RaceSession session, String notes) {
        return enterBox(session, session.getKartNumber(), null, notes);
    }

    @Transactional
    public PitStop enterBox(RaceSession session, String kartNumber, String notes) {
        return enterBox(session, kartNumber, null, notes);
    }

    @Transactional
    public PitStop enterBox(RaceSession session, String kartNumber, String teamName, String notes) {
        String sessionId = session.getId();

        // Reject if there's already an open pit stop
        Optional<PitStop> existing = pitStopRepository
                .findBySessionIdAndKartNumberAndExitTimeIsNull(sessionId, kartNumber);
        if (existing.isPresent()) {
            throw new IllegalStateException(
                    "Kart " + kartNumber + " is already in the box (pit stop #" + existing.get().getId() + ")");
        }

        // Use the last recorded lap number as the entry lap
        int entryLap = lapRepository.findMaxLapNumber(sessionId, kartNumber)
                .orElse(0);

        PitStop.PitStopBuilder pitStopBuilder = PitStop.builder()
                .kartNumber(kartNumber)
                .teamName(teamName)
                .sessionId(sessionId)
                .entryLapNumber(entryLap)
                .entryTime(Instant.now())
                .notes(notes);

        Optional<PitStop> previousStop = pitStopRepository
                .findFirstBySessionIdAndKartNumberOrderByEntryTimeDesc(sessionId, kartNumber);
        int afterLap = previousStop
                .map(stop -> stop.getExitLapNumber() != null ? stop.getExitLapNumber() : stop.getEntryLapNumber())
                .orElse(0);
        List<Lap> completedStint = lapRepository.findStintLaps(
                        sessionId, kartNumber, afterLap, entryLap).stream()
                .filter(lap -> !Objects.equals(lap.getLapNumber(), entryLap))
                .toList();
        long averageLapMs = Math.round(completedStint.stream()
                .mapToLong(Lap::getLapTimeMs)
                .average()
                .orElse(0));
        if (averageLapMs > 0) {
            pitStopBuilder.stintAvgLapMs(averageLapMs).stintLapCount(completedStint.size());
        }

        previousStop
                .filter(stop -> stop.getAssignedLaneKartId() != null
                        || stop.getAssignedPhysicalKartNumber() != null)
                .ifPresent(previous -> {
                    Long returnedLaneKartId = previous.getAssignedLaneKartId();
                    String legacyTrackingKey = previous.getAssignedPhysicalKartNumber();
                    if (returnedLaneKartId != null) {
                        laneQueueService.returnKart(
                                returnedLaneKartId, previous.getLaneName(), teamName, kartNumber);
                        pitStopBuilder
                                .completedLaneKartId(returnedLaneKartId)
                                .completedKartTeamName(teamName)
                                .completedKartTransponderNumber(kartNumber);
                    } else {
                        laneQueueService.returnKart(legacyTrackingKey, previous.getLaneName());
                        pitStopBuilder.completedPhysicalKartNumber(legacyTrackingKey);
                    }
                    pitStopBuilder
                            .completedPhysicalKartLaneName(previous.getLaneName());
                });

        PitStop pitStop = pitStopBuilder.build();

        PitStop saved = pitStopRepository.save(pitStop);
        log.info("Kart {} entered box at lap {} (pit stop #{})", kartNumber, entryLap, saved.getId());

        markPitLap(sessionId, kartNumber, entryLap);

        // Compute pre-pit average immediately (post-pit will be computed on exit)
        lapAnalysisService.computeWindow(saved);

        sseEmitterService.broadcastLaneUpdate(sessionId);
        sseEmitterService.broadcastPitEntry(sessionId, saved);
        return saved;
    }

    /**
     * Called when pit crew presses "EXIT BOX" or live timing reports the kart back on track.
     * Closes the pit stop, records exit lap, and computes full pre/post averages.
     */
    @Transactional
    public LapWindowDto exitBox(RaceSession session, String notes) {
        return exitBox(session, session.getKartNumber(), notes);
    }

    @Transactional
    public LapWindowDto exitBox(RaceSession session, String kartNumber, String notes) {
        String sessionId = session.getId();

        PitStop pitStop = pitStopRepository
                .findBySessionIdAndKartNumberAndExitTimeIsNull(sessionId, kartNumber)
                .orElseThrow(() -> new IllegalStateException(
                        "No open pit stop found for kart " + kartNumber));
        int exitLap = lapRepository.findMaxLapNumber(sessionId, kartNumber)
                .orElse(pitStop.getEntryLapNumber());

        pitStop.setExitTime(Instant.now());
        pitStop.setExitLapNumber(exitLap);
        if (pitStop.getAssignedLaneKartId() != null) {
            laneQueueService.markKartOnTrack(pitStop.getAssignedLaneKartId());
        } else if (pitStop.getAssignedPhysicalKartNumber() != null) {
            laneQueueService.markKartOnTrack(pitStop.getAssignedPhysicalKartNumber());
        }
        if (notes != null && !notes.isBlank()) {
            pitStop.setNotes(
                    pitStop.getNotes() != null
                            ? pitStop.getNotes() + " | " + notes
                            : notes
            );
        }
        pitStopRepository.save(pitStop);
        if (session.getKartNumber().equals(kartNumber)) {
            timingMessageService.markTimePenaltiesServedIfMet(sessionId, pitStop.getBoxDurationMs());
        }

        log.info("Kart {} exited box at lap {} (pit stop #{}, duration {}ms)",
                kartNumber, exitLap, pitStop.getId(), pitStop.getBoxDurationMs());

        // Now we can compute the full window including post-pit laps
        LapWindowDto window = lapAnalysisService.computeWindow(pitStop);

        sseEmitterService.broadcastLaneUpdate(sessionId);
        sseEmitterService.broadcastPitExit(sessionId, pitStop);
        return window;
    }

    @Transactional
    public List<PitStop> getPitStops(String sessionId, String kartNumber) {
        ensureHistoricalPitStops(sessionId, kartNumber);
        return pitStopRepository.findBySessionIdAndKartNumberOrderByEntryTimeAsc(sessionId, kartNumber);
    }

    @Transactional
    public List<PitStop> getAllPitStops(String sessionId) {
        ensureHistoricalPitStops(sessionId, null);
        return pitStopRepository.findBySessionIdOrderByEntryTimeAsc(sessionId);
    }

    @Transactional
    public void completeSessionKarts(String sessionId) {
        Map<String, PitStop> latestStopByTransponder = new HashMap<>();
        for (PitStop stop : pitStopRepository.findBySessionIdOrderByEntryTimeAsc(sessionId)) {
            latestStopByTransponder.put(stop.getKartNumber(), stop);
        }

        for (PitStop latestStop : latestStopByTransponder.values()) {
            Long laneKartId = latestStop.getAssignedLaneKartId();
            String legacyTrackingKey = latestStop.getAssignedPhysicalKartNumber();
            if (laneKartId == null && legacyTrackingKey == null) {
                continue;
            }

            if (latestStop.getExitTime() != null) {
                int afterLap = latestStop.getExitLapNumber() != null
                        ? latestStop.getExitLapNumber()
                        : latestStop.getEntryLapNumber();
                int throughLap = lapRepository.findMaxLapNumber(sessionId, latestStop.getKartNumber())
                        .orElse(afterLap);
                List<Lap> completedStint = lapRepository.findStintLaps(
                        sessionId, latestStop.getKartNumber(), afterLap, throughLap);
                if (!completedStint.isEmpty()) {
                    long averageLapMs = Math.round(completedStint.stream()
                            .mapToLong(Lap::getLapTimeMs)
                            .average()
                            .orElse(0));
                    if (laneKartId != null) {
                        latestStop.setCompletedLaneKartId(laneKartId);
                        latestStop.setCompletedKartTeamName(latestStop.getTeamName());
                        latestStop.setCompletedKartTransponderNumber(latestStop.getKartNumber());
                    } else {
                        latestStop.setCompletedPhysicalKartNumber(legacyTrackingKey);
                    }
                    latestStop.setCompletedPhysicalKartLaneName(latestStop.getLaneName());
                    latestStop.setStintAvgLapMs(averageLapMs > 0 ? averageLapMs : null);
                    latestStop.setStintLapCount(completedStint.size());
                }
            }

            if (laneKartId != null) {
                laneQueueService.returnKart(
                        laneKartId, latestStop.getLaneName(),
                        latestStop.getTeamName(), latestStop.getKartNumber());
            } else {
                laneQueueService.returnKart(legacyTrackingKey, latestStop.getLaneName());
            }
            latestStop.setAssignedLaneKartId(null);
            latestStop.setAssignedLaneKartTeamName(null);
            latestStop.setAssignedLaneKartTransponderNumber(null);
            latestStop.setAssignedPhysicalKartNumber(null);
            pitStopRepository.save(latestStop);
        }
    }

    public List<KartPerformanceDto> getLatestKartPerformance() {
        return getLatestKartPerformance(null);
    }

    public List<KartPerformanceDto> getLatestKartPerformance(String sessionId) {
        List<PitStop> allStops = sessionId == null
                ? pitStopRepository.findAllBySessionCreatedAtDescending()
                : pitStopRepository.findBySessionIdOrderByEntryTimeAsc(sessionId);
        Map<Long, String> latestSessionByKart = new HashMap<>();
        for (PitStop stop : allStops) {
            Long laneKartId = completedLaneKartId(stop);
            if (laneKartId != null) {
                latestSessionByKart.putIfAbsent(laneKartId, stop.getSessionId());
            }
        }

        Map<Long, PitStop> latestStintByKart = new HashMap<>();
        for (PitStop stop : allStops) {
            Long laneKartId = completedLaneKartId(stop);
            if (laneKartId == null
                    || !Objects.equals(latestSessionByKart.get(laneKartId), stop.getSessionId())
                    || stop.getStintAvgLapMs() == null
                    || stop.getStintLapCount() == null) {
                continue;
            }
            PitStop previous = latestStintByKart.get(laneKartId);
            if (previous == null || stop.getEntryTime().isAfter(previous.getEntryTime())) {
                latestStintByKart.put(laneKartId, stop);
            }
        }

        return latestStintByKart.entrySet().stream()
                .map(entry -> {
                    PitStop latestStint = entry.getValue();
                    return new KartPerformanceDto(
                            entry.getKey(),
                            latestStint.getStintAvgLapMs(),
                            latestStint.getStintLapCount());
                })
                .sorted(Comparator.comparing(KartPerformanceDto::laneKartId))
                .toList();
    }

    public List<LapWindowDto> getAllWindows(String sessionId, String kartNumber) {
        ensureHistoricalPitStops(sessionId, kartNumber);
        return lapAnalysisService.computeAllWindows(sessionId, kartNumber);
    }

    private void ensureHistoricalPitStops(String sessionId, String kartNumber) {
        List<Lap> candidateLaps = kartNumber == null
                ? lapRepository.findBySessionIdOrderByLapNumberAsc(sessionId)
                : lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc(sessionId, kartNumber);
        for (Lap lap : candidateLaps) {
            if (!lap.isPitLap() || lap.isPitLapAutoDetected()) continue;
            boolean stopExists = pitStopRepository
                    .findBySessionIdAndKartNumberOrderByEntryTimeAsc(sessionId, lap.getKartNumber()).stream()
                    .anyMatch(stop -> stop.getEntryLapNumber().equals(lap.getLapNumber()));
            if (stopExists) continue;
            Instant pitAt = lap.getTimestamp() == null ? Instant.now() : lap.getTimestamp();
            pitStopRepository.save(PitStop.builder()
                    .sessionId(sessionId)
                    .kartNumber(lap.getKartNumber())
                    .entryLapNumber(lap.getLapNumber())
                    .exitLapNumber(lap.getLapNumber())
                    .entryTime(pitAt)
                    .exitTime(pitAt)
                    .notes("Reconstructed from stored pit lap")
                    .build());
        }
    }

    public Optional<PitStop> getOpenPitStop(String sessionId, String kartNumber) {
        return pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull(sessionId, kartNumber);
    }

    public boolean isPitLap(String sessionId, String kartNumber, int lapNumber) {
        return pitStopRepository.existsForPitLap(sessionId, kartNumber, lapNumber, lapNumber - 1);
    }

    @Transactional
    public PitStop assignLane(String sessionId, Long pitStopId, String requestedLane) {
        PitStop pitStop = pitStopRepository.findById(pitStopId)
                .orElseThrow(() -> new IllegalArgumentException("Pit stop was not found"));
        if (!pitStop.getSessionId().equals(sessionId)) {
            throw new IllegalArgumentException("Pit stop does not belong to this session");
        }

        if (!pitStop.isOpen()) {
            throw new IllegalStateException("Only a transponder waiting in the box can be assigned a kart");
        }
        if (pitStop.getAssignedLaneKartId() != null || pitStop.getAssignedPhysicalKartNumber() != null) {
            throw new IllegalStateException("A lane kart is already assigned to this transponder");
        }

        if (pitStop.getCompletedLaneKartId() == null && pitStop.getCompletedPhysicalKartNumber() == null
                && pitStopRepository.findFirstBySessionIdAndKartNumberOrderByEntryTimeDesc(
                        sessionId, pitStop.getKartNumber()).filter(
                        stop -> !stop.getId().equals(pitStop.getId())
                                && (stop.getAssignedLaneKartId() != null
                                || stop.getAssignedPhysicalKartNumber() != null)).isEmpty()) {
            var initialKart = laneQueueService.createInitialReturnedKart(
                    sessionId, requestedLane, pitStop.getTeamName(), pitStop.getKartNumber());
            pitStop.setCompletedLaneKartId(initialKart.id());
            pitStop.setCompletedKartTeamName(pitStop.getTeamName());
            pitStop.setCompletedKartTransponderNumber(pitStop.getKartNumber());
            pitStop.setCompletedPhysicalKartLaneName(initialKart.laneName());

            int entryLap = pitStop.getEntryLapNumber();
            List<Lap> completedStint = lapRepository.findStintLaps(
                            sessionId, pitStop.getKartNumber(), 0, entryLap).stream()
                    .filter(lap -> !lap.isPitLap())
                    .filter(lap -> !Objects.equals(lap.getLapNumber(), entryLap))
                    .toList();
            long averageLapMs = Math.round(completedStint.stream()
                    .mapToLong(Lap::getLapTimeMs)
                    .average()
                    .orElse(0));
            pitStop.setStintAvgLapMs(averageLapMs > 0 ? averageLapMs : null);
            pitStop.setStintLapCount(completedStint.size());
        }

        var physicalKart = laneQueueService.assignNextKart(sessionId, requestedLane);
        pitStop.setLaneName(physicalKart.laneName());
        pitStop.setAssignedLaneKartId(physicalKart.id());
        pitStop.setAssignedLaneKartTeamName(physicalKart.lastTeamName());
        pitStop.setAssignedLaneKartTransponderNumber(physicalKart.lastTransponderNumber());
        pitStop.setAssignedBy(PitStop.AssignedBy.MANUAL);
        PitStop saved = pitStopRepository.save(pitStop);
        sseEmitterService.broadcastLaneUpdate(sessionId);
        return saved;
    }

    private Long completedLaneKartId(PitStop stop) {
        if (stop.getCompletedLaneKartId() != null) return stop.getCompletedLaneKartId();
        return stop.getCompletedPhysicalKartNumber() == null
                ? null
                : laneQueueService.findLaneKartId(stop.getCompletedPhysicalKartNumber()).orElse(null);
    }

    private void markPitLap(String sessionId, String kartNumber, int lapNumber) {
        if (lapNumber <= 0) return;
        lapRepository.findBySessionIdAndKartNumberAndLapNumber(sessionId, kartNumber, lapNumber)
                .filter(lap -> !lap.isPitLap() || lap.isPitLapAutoDetected())
                .ifPresent(lap -> {
                    lap.setPitLap(true);
                    lap.setPitLapAutoDetected(false);
                    lap.setPitLapManuallySet(false);
                    Lap savedLap = lapRepository.save(lap);
                    sseEmitterService.broadcastLap(sessionId, savedLap);
                });
    }
}
