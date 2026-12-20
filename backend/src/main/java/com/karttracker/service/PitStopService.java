package com.karttracker.service;

import com.karttracker.dto.LapWindowDto;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PitStopService {

    private final PitStopRepository pitStopRepository;
    private final LapRepository lapRepository;
    private final LapAnalysisService lapAnalysisService;
    private final SseEmitterService sseEmitterService;
    private final LaneSettingsService laneSettingsService;

    /**
     * Called when pit crew presses "ENTER BOX".
     * Records the current lap number and timestamp.
     */
    public PitStop enterBox(RaceSession session, String notes) {
        return enterBox(session, session.getKartNumber(), notes);
    }

    public PitStop enterBox(RaceSession session, String kartNumber, String notes) {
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

        PitStop pitStop = PitStop.builder()
                .kartNumber(kartNumber)
                .sessionId(sessionId)
                .entryLapNumber(entryLap)
                .entryTime(Instant.now())
                .notes(notes)
                .build();

        PitStop saved = pitStopRepository.save(pitStop);
        log.info("Kart {} entered box at lap {} (pit stop #{})", kartNumber, entryLap, saved.getId());

        // Compute pre-pit average immediately (post-pit will be computed on exit)
        lapAnalysisService.computeWindow(saved);

        sseEmitterService.broadcastPitEntry(sessionId, saved);
        return saved;
    }

    /**
     * Called when pit crew presses "EXIT BOX".
     * Closes the pit stop, records exit lap, computes full pre/post averages.
     */
    public LapWindowDto exitBox(RaceSession session, String notes) {
        return exitBox(session, session.getKartNumber(), notes);
    }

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
        if (notes != null && !notes.isBlank()) {
            pitStop.setNotes(
                    pitStop.getNotes() != null
                            ? pitStop.getNotes() + " | " + notes
                            : notes
            );
        }
        pitStopRepository.save(pitStop);

        log.info("Kart {} exited box at lap {} (pit stop #{}, duration {}ms)",
                kartNumber, exitLap, pitStop.getId(), pitStop.getBoxDurationMs());

        // Now we can compute the full window including post-pit laps
        LapWindowDto window = lapAnalysisService.computeWindow(pitStop);

        sseEmitterService.broadcastPitExit(sessionId, pitStop);
        return window;
    }

    public List<PitStop> getPitStops(String sessionId, String kartNumber) {
        return pitStopRepository.findBySessionIdAndKartNumberOrderByEntryTimeAsc(sessionId, kartNumber);
    }

    public List<PitStop> getAllPitStops(String sessionId) {
        return pitStopRepository.findBySessionIdOrderByEntryTimeAsc(sessionId);
    }

    public List<LapWindowDto> getAllWindows(String sessionId, String kartNumber) {
        return lapAnalysisService.computeAllWindows(sessionId, kartNumber);
    }

    public Optional<PitStop> getOpenPitStop(String sessionId, String kartNumber) {
        return pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull(sessionId, kartNumber);
    }

    public PitStop assignLane(String sessionId, Long pitStopId, String requestedLane) {
        PitStop pitStop = pitStopRepository.findById(pitStopId)
                .orElseThrow(() -> new IllegalArgumentException("Pit stop was not found"));
        if (!pitStop.getSessionId().equals(sessionId)) {
            throw new IllegalArgumentException("Pit stop does not belong to this session");
        }

        String laneName = laneSettingsService.requireConfiguredLane(requestedLane);
        List<PitStop> stops = pitStopRepository
                .findBySessionIdAndKartNumberOrderByEntryTimeAsc(sessionId, pitStop.getKartNumber());
        int stopIndex = -1;
        for (int i = 0; i < stops.size(); i++) {
            if (stops.get(i).getId().equals(pitStopId)) {
                stopIndex = i;
                break;
            }
        }
        if (stopIndex < 0) {
            throw new IllegalArgumentException("Pit stop was not found in this session");
        }

        int afterLap = 0;
        if (stopIndex > 0) {
            PitStop previousStop = stops.get(stopIndex - 1);
            afterLap = previousStop.getExitLapNumber() != null
                    ? previousStop.getExitLapNumber()
                    : previousStop.getEntryLapNumber();
        }
        List<com.karttracker.model.Lap> stintLaps = lapRepository.findStintLaps(
                sessionId, pitStop.getKartNumber(), afterLap, pitStop.getEntryLapNumber());
        double average = stintLaps.stream()
                .mapToLong(com.karttracker.model.Lap::getLapTimeMs)
                .average()
                .orElse(0);
        long averageLapMs = Math.round(average);

        pitStop.setLaneName(laneName);
        pitStop.setStintAvgLapMs(averageLapMs > 0 ? averageLapMs : null);
        pitStop.setStintLapCount(stintLaps.size());
        return pitStopRepository.save(pitStop);
    }
}
