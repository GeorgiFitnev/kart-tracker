package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.repository.PitStopRepository;
import com.karttracker.repository.LapRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PitLapDetectionService {

    private static final int NEIGHBORS_PER_SIDE = 3;
    private static final int MAX_NEIGHBOR_DISTANCE = 6;
    private static final int MIN_REFERENCE_LAPS = 4;
    private static final long MIN_SHORT_LAP_GAP_MS = 10_000;
    private static final long MIN_LONG_PIT_LAP_TIME_MS = 120_000;

    private final LapRepository lapRepository;
    private final SseEmitterService sseEmitterService;
    private final PitStopRepository pitStopRepository;

    @Value("${karttracker.pitlaps.heuristic.enabled:false}")
    private boolean heuristicEnabled;

    @Transactional
    public void reconcileProviderPitRows(
            String sessionId, String kartNumber, List<ApexStatisticsParser.PitRow> pitRows) {
        java.util.Set<Integer> providerPitLaps = pitRows.stream()
                .map(ApexStatisticsParser.PitRow::lapNumber)
                .collect(java.util.stream.Collectors.toSet());
        List<Lap> laps = lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc(sessionId, kartNumber);
        for (Lap lap : laps) {
            if (lap.isPitLapManuallySet()) continue;
            boolean providerFlag = providerPitLaps.contains(lap.getLapNumber());
            if (lap.isPitLap() != providerFlag
                    || lap.isPitLapAutoDetected()
                    || lap.getPitLapSource() == null
                    || (providerFlag && lap.getPitLapSource() != Lap.PitLapSource.PROVIDER)) {
                lap.setPitLap(providerFlag);
                lap.setPitLapAutoDetected(false);
                lap.setPitLapSource(providerFlag ? Lap.PitLapSource.PROVIDER : null);
                Lap saved = lapRepository.save(lap);
                sseEmitterService.broadcastLap(sessionId, saved);
            }
        }

        if (pitStopRepository == null) return;
        for (ApexStatisticsParser.PitRow row : pitRows) {
            Long durationMs = ApexStatisticsParser.pitDurationMs(row);
            List<PitStop> existing = pitStopRepository
                    .findBySessionIdAndKartNumberOrderByEntryTimeAsc(sessionId, kartNumber);
            PitStop stop = existing.stream()
                    .filter(candidate -> candidate.getEntryLapNumber().equals(row.lapNumber()))
                    .findFirst().orElse(null);
            if (stop == null) {
                Lap pitLap = lapRepository.findBySessionIdAndKartNumberAndLapNumber(
                        sessionId, kartNumber, row.lapNumber()).orElse(null);
                java.time.Instant pitAt = pitLap == null || pitLap.getTimestamp() == null
                        ? java.time.Instant.now()
                        : pitLap.getTimestamp();
                stop = PitStop.builder()
                        .sessionId(sessionId)
                        .kartNumber(kartNumber)
                        .entryLapNumber(row.lapNumber())
                        .exitLapNumber(row.lapNumber())
                        .entryTime(pitAt)
                        .exitTime(durationMs == null ? pitAt : pitAt.plusMillis(durationMs))
                        .notes("Detected from timing Pits section")
                        .build();
            } else if (stop.getExitTime() == null
                    && "Detected from timing Pits section".equals(stop.getNotes())) {
                stop.setExitLapNumber(row.lapNumber());
                stop.setExitTime(stop.getEntryTime().plusMillis(durationMs == null ? 0 : durationMs));
            } else if ("Detected from timing Pits section".equals(stop.getNotes())
                    && durationMs != null
                    && (stop.getBoxDurationMs() == null || stop.getBoxDurationMs() <= 0)) {
                stop.setExitTime(stop.getEntryTime().plusMillis(durationMs));
            }
            pitStopRepository.save(stop);
        }
    }

    @Transactional
    public void detectPitLaps(String sessionId, String kartNumber) {
        if (!heuristicEnabled) {
            return;
        }
        List<Lap> laps = lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc(sessionId, kartNumber);
        for (int index = 0; index < laps.size(); index++) {
            Lap lap = laps.get(index);
            if (lap.isPitLapManuallySet() || (lap.isPitLap() && !lap.isPitLapAutoDetected())) {
                continue;
            }

            List<Long> referenceTimes = surroundingLapTimes(laps, index);
            boolean enoughReferences = referenceTimes.size() >= MIN_REFERENCE_LAPS;
            boolean canRecheckPreviousAutoDetection =
                    lap.isPitLap() && lap.isPitLapAutoDetected();
            if (!enoughReferences && !canRecheckPreviousAutoDetection) {
                continue;
            }

            long baselineMs = enoughReferences ? median(referenceTimes) : 0;
            boolean longPitLap = enoughReferences
                    && lap.getLapTimeMs() > MIN_LONG_PIT_LAP_TIME_MS
                    && lap.getLapTimeMs() >= baselineMs + baselineMs / 2;
            boolean shortPitLap = enoughReferences
                    && baselineMs - lap.getLapTimeMs() >= MIN_SHORT_LAP_GAP_MS
                    && lap.getLapTimeMs() * 10 <= baselineMs * 9;
            boolean detected = longPitLap || shortPitLap;
            if (detected == lap.isPitLap() && detected == lap.isPitLapAutoDetected()) {
                continue;
            }

            lap.setPitLap(detected);
            lap.setPitLapAutoDetected(detected);
            Lap saved = lapRepository.save(lap);
            sseEmitterService.broadcastLap(sessionId, saved);
            log.debug("Pit-lap heuristic {} lap {} for transponder {}",
                    detected ? "flagged" : "cleared", lap.getLapNumber(), kartNumber);
        }
    }

    private static List<Long> surroundingLapTimes(List<Lap> laps, int index) {
        List<Long> times = new ArrayList<>(NEIGHBORS_PER_SIDE * 2);
        collectSide(laps, index, -1, times);
        collectSide(laps, index, 1, times);
        return times;
    }

    private static void collectSide(List<Lap> laps, int index, int direction, List<Long> times) {
        int collected = 0;
        for (int distance = 1; distance <= MAX_NEIGHBOR_DISTANCE && collected < NEIGHBORS_PER_SIDE; distance++) {
            int neighborIndex = index + direction * distance;
            if (neighborIndex < 0 || neighborIndex >= laps.size()) {
                continue;
            }
            Lap neighbor = laps.get(neighborIndex);
            if (neighbor.isPitLap()) {
                continue;
            }
            times.add(neighbor.getLapTimeMs());
            collected++;
        }
    }

    private static long median(List<Long> values) {
        List<Long> sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        if (sorted.size() % 2 == 1) {
            return sorted.get(middle);
        }
        long lower = sorted.get(middle - 1);
        long upper = sorted.get(middle);
        return lower + (upper - lower) / 2;
    }
}
