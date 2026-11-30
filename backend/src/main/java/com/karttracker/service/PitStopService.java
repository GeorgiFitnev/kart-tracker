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

    /**
     * Called when pit crew presses "ENTER BOX".
     * Records the current lap number and timestamp.
     */
    public PitStop enterBox(RaceSession session, String notes) {
        String kartNumber = session.getKartNumber();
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
        String kartNumber = session.getKartNumber();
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

    public List<LapWindowDto> getAllWindows(String sessionId, String kartNumber) {
        return lapAnalysisService.computeAllWindows(sessionId, kartNumber);
    }

    public Optional<PitStop> getOpenPitStop(String sessionId, String kartNumber) {
        return pitStopRepository.findBySessionIdAndKartNumberAndExitTimeIsNull(sessionId, kartNumber);
    }
}
