package com.karttracker.service;

import com.karttracker.dto.LapWindowDto;
import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class LapAnalysisService {

    private final LapRepository lapRepository;
    private final PitStopRepository pitStopRepository;

    @Value("${karttracker.analysis.pre-pit-window:5}")
    private int prePitWindow;

    @Value("${karttracker.analysis.post-pit-window:5}")
    private int postPitWindow;

    /** Total laps skipped after leaving the box, including the automatically excluded out-lap */
    @Value("${karttracker.analysis.post-pit-skip-laps:1}")
    private int postPitSkip;

    /**
     * Compute lap average windows around a pit stop.
     * Fetches N laps before and after the pit entry lap, calculates averages and delta.
     */
    public LapWindowDto computeWindow(PitStop pitStop) {
        String sessionId = pitStop.getSessionId();
        String kartNumber = pitStop.getKartNumber();
        int pitLapNumber = pitStop.getEntryLapNumber();

        // Pre-pit laps (returned desc from DB, so reverse for chronological order)
        List<Lap> preLaps = lapRepository.findPrePitLaps(
                sessionId, kartNumber, pitLapNumber, PageRequest.of(0, prePitWindow));
        Collections.reverse(preLaps);

        // The pit lap itself
        Optional<Lap> pitLapOpt = lapRepository.findBySessionIdAndKartNumberAndLapNumber(sessionId, kartNumber, pitLapNumber);

        // Post-pit laps. The first lap after the pit lap is the out-lap and is excluded.
        List<Lap> postLaps = List.of();
        if (pitStop.getExitLapNumber() != null) {
            int skipLaps = Math.max(1, postPitSkip);
            List<Lap> fetched = lapRepository.findPostPitLaps(
                    sessionId, kartNumber, pitStop.getExitLapNumber(),
                    PageRequest.of(0, postPitWindow + skipLaps));
            postLaps = fetched.stream()
                    .filter(lap -> lap.getLapNumber() > pitLapNumber + skipLaps)
                    .limit(postPitWindow)
                    .toList();
        }

        long prePitAvg = computeAvg(preLaps);
        long postPitAvg = computeAvg(postLaps);
        long delta = postLaps.isEmpty() || preLaps.isEmpty() ? 0 : postPitAvg - prePitAvg;

        LapWindowDto dto = LapWindowDto.builder()
                .kartNumber(kartNumber)
                .sessionId(sessionId)
                .pitStopId(pitStop.getId())
                .pitEntryLap(pitLapNumber)
                .prePitLaps(preLaps.stream().map(this::toDto).toList())
                .prePitAvgMs(prePitAvg > 0 ? prePitAvg : null)
                .prePitAvgFormatted(prePitAvg > 0 ? formatMs(prePitAvg) : "—")
                .pitLap(pitLapOpt.map(this::toDto).orElse(null))
                .postPitLaps(postLaps.stream().map(this::toDto).toList())
                .postPitAvgMs(postPitAvg > 0 ? postPitAvg : null)
                .postPitAvgFormatted(postPitAvg > 0 ? formatMs(postPitAvg) : "—")
                .deltaMs(delta)
                .deltaFormatted(formatDelta(delta))
                .build();

        // Persist averages back to the pit stop record
        pitStop.setPrePitAvgMs(prePitAvg > 0 ? prePitAvg : null);
        pitStop.setPostPitAvgMs(postPitAvg > 0 ? postPitAvg : null);
        pitStop.setPrePitLapCount(preLaps.size());
        pitStop.setPostPitLapCount(postLaps.size());
        pitStopRepository.save(pitStop);

        return dto;
    }

    /** Recompute windows for all pit stops in a session (e.g. after bulk lap import) */
    public List<LapWindowDto> computeAllWindows(String sessionId, String kartNumber) {
        return pitStopRepository
                .findBySessionIdAndKartNumberOrderByEntryTimeAsc(sessionId, kartNumber)
                .stream()
                .map(this::computeWindow)
                .toList();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private long computeAvg(List<Lap> laps) {
        if (laps.isEmpty()) return 0;
        return (long) laps.stream()
                .mapToLong(Lap::getLapTimeMs)
                .average()
                .orElse(0);
    }

    private LapWindowDto.LapDto toDto(Lap lap) {
        return LapWindowDto.LapDto.builder()
                .lapNumber(lap.getLapNumber())
                .lapTimeMs(lap.getLapTimeMs())
                .lapTimeFormatted(lap.getFormattedLapTime())
                .pitLap(lap.isPitLap())
                .build();
    }

    public static String formatMs(long ms) {
        long minutes = ms / 60000;
        long seconds = (ms % 60000) / 1000;
        long millis = ms % 1000;
        return String.format("%d:%02d.%03d", minutes, seconds, millis);
    }

    private String formatDelta(long delta) {
        if (delta == 0) return "±0.000";
        String sign = delta > 0 ? "+" : "-";
        long abs = Math.abs(delta);
        long seconds = abs / 1000;
        long millis = abs % 1000;
        return String.format("%s%d.%03d", sign, seconds, millis);
    }
}
