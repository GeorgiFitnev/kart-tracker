package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.model.AdjustedStandingsSettings;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSetup;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.AdjustedStandingsSettingsRepository;
import com.karttracker.repository.PitStopRepository;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.repository.RaceSetupRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AdjustedStandingsService {

    private static final Set<String> PIT_COST_MODES = Set.of("minimum", "measured", "override");
    private static final Set<String> REFERENCE_LAP_MODES = Set.of("field", "category", "manual");
    private static final int DEFAULT_TRACK_MINIMUM_SECONDS = 135;

    private final FieldStateService fieldStateService;
    private final RaceSessionRepository raceSessionRepository;
    private final RaceSetupRepository raceSetupRepository;
    private final RaceSetupService raceSetupService;
    private final RaceBlueprintService raceBlueprintService;
    private final AdjustedStandingsSettingsRepository settingsRepository;
    private final PitStopRepository pitStopRepository;
    private final SseEmitterService sseEmitterService;

    @Transactional(readOnly = true)
    public AdjustedStandingsCalculator.Result getStandings(String sessionId) {
        RaceSession session = raceSessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session was not found"));
        Instant observedAt = Instant.now();
        List<FieldStateService.FieldParticipant> field = fieldStateService.getField(sessionId);
        RaceSetup setup = raceSetupRepository.findById(sessionId).orElse(null);
        AdjustedStandingsSettings settings = settingsRepository.findById(sessionId)
                .orElseGet(() -> defaultSettings(sessionId));
        List<Long> pitDurations = pitStopRepository.findBySessionIdOrderByEntryTimeAsc(sessionId).stream()
                .filter(stop -> stop.getExitTime() != null)
                .map(PitStop::getBoxDurationMs)
                .filter(duration -> duration != null && duration > 0)
                .toList();

        return AdjustedStandingsCalculator.computeAdjustedStandings(field, new AdjustedStandingsCalculator.Config(
                setup != null,
                mandatoryStops(setup),
                trackMinimumPitCostSeconds(setup),
                settings.getPitCostMode(),
                settings.getPitCostOverrideSeconds(),
                pitDurations,
                settings.getReferenceLapMode(),
                settings.getManualReferenceLapMs(),
                "category",
                session.getKartNumber(),
                observedAt));
    }

    @Transactional
    public AdjustedStandingsCalculator.Result updateSettings(
            String sessionId,
            SettingsUpdate request
    ) {
        if (request == null) throw new IllegalArgumentException("Settings are required");
        String pitCostMode = normalizeMode(request.pitCostMode(), PIT_COST_MODES, "pit cost mode");
        String referenceLapMode = normalizeMode(
                request.referenceLapMode(), REFERENCE_LAP_MODES, "reference lap mode");
        if ("override".equals(pitCostMode)
                && (request.pitCostOverrideSeconds() == null || request.pitCostOverrideSeconds() < 1)) {
            throw new IllegalArgumentException("Enter a positive pit-cost override in seconds.");
        }
        if (request.pitCostOverrideSeconds() != null && request.pitCostOverrideSeconds() < 1) {
            throw new IllegalArgumentException("Pit-cost override must be positive.");
        }
        if ("manual".equals(referenceLapMode)
                && (request.manualReferenceLapMs() == null || request.manualReferenceLapMs() < 1)) {
            throw new IllegalArgumentException("Enter a positive manual reference lap.");
        }
        if (request.manualReferenceLapMs() != null && request.manualReferenceLapMs() < 1) {
            throw new IllegalArgumentException("Manual reference lap must be positive.");
        }

        AdjustedStandingsSettings settings = settingsRepository.findById(sessionId)
                .orElseGet(() -> defaultSettings(sessionId));
        settings.setPitCostMode(pitCostMode);
        settings.setPitCostOverrideSeconds(request.pitCostOverrideSeconds());
        settings.setReferenceLapMode(referenceLapMode);
        settings.setManualReferenceLapMs(request.manualReferenceLapMs());
        settingsRepository.save(settings);
        sseEmitterService.requestAdjustedStandingsUpdate(sessionId);
        return getStandings(sessionId);
    }

    private Map<String, Integer> mandatoryStops(RaceSetup setup) {
        if (setup == null) return Map.of();
        JsonNode overrides = raceSetupService.categoryOverrides(setup);
        Map<String, Integer> result = new HashMap<>();
        for (String category : List.of("PRO", "GOLD", "SILVER")) {
            JsonNode mandatory = overrides.path(category).path("mandatoryStops");
            if (mandatory.canConvertToInt() && mandatory.asInt() >= 0) {
                result.put(category, mandatory.asInt());
            }
        }
        return Map.copyOf(result);
    }

    private double trackMinimumPitCostSeconds(RaceSetup setup) {
        String trackId = setup == null ? null : setup.getTrackId();
        if (trackId == null || trackId.isBlank()) return DEFAULT_TRACK_MINIMUM_SECONDS;
        for (JsonNode track : raceBlueprintService.getDocument().path("tracks")) {
            if (trackId.equals(track.path("id").asText())) {
                return track.path("minPitSeconds").asInt(DEFAULT_TRACK_MINIMUM_SECONDS);
            }
        }
        return DEFAULT_TRACK_MINIMUM_SECONDS;
    }

    private static String normalizeMode(String value, Set<String> allowed, String label) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported " + label + ".");
        }
        return normalized;
    }

    private static AdjustedStandingsSettings defaultSettings(String sessionId) {
        return AdjustedStandingsSettings.builder()
                .sessionId(sessionId)
                .pitCostMode("minimum")
                .referenceLapMode("field")
                .build();
    }

    public record SettingsUpdate(
            String pitCostMode,
            Integer pitCostOverrideSeconds,
            String referenceLapMode,
            Long manualReferenceLapMs
    ) { }
}
