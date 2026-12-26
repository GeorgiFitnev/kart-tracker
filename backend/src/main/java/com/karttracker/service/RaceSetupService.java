package com.karttracker.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.RaceSetup;
import com.karttracker.repository.RaceSetupRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class RaceSetupService {

    private final RaceSetupRepository raceSetupRepository;
    private final RaceBlueprintService raceBlueprintService;
    private final ObjectMapper objectMapper;

    @Transactional
    public RaceSetup initialize(String sessionId, int durationHours) {
        RaceSetup existing = raceSetupRepository.findById(sessionId).orElse(null);
        if (existing != null) return existing;
        JsonNode race = raceBlueprintService.getRace(durationHours);
        RaceSetup setup = RaceSetup.builder()
                .sessionId(sessionId)
                .durationHours(durationHours)
                .blueprintId("keb-2025")
                .categoryOverridesJson(serialize(categoryDefaults(race)))
                .build();
        return raceSetupRepository.save(setup);
    }

    @Transactional(readOnly = true)
    public RaceSetup getOrInitialize(String sessionId) {
        return raceSetupRepository.findById(sessionId)
                .orElseGet(() -> initialize(sessionId,
                        raceBlueprintService.getRaceDurations().get(0).path("durationHours").asInt()));
    }

    @Transactional
    public RaceSetup update(String sessionId, Integer durationHours,
                            JsonNode categoryOverrides, String trackId) {
        if (durationHours == null) {
            throw new IllegalArgumentException("Race duration is required");
        }
        raceBlueprintService.getRace(durationHours);
        RaceSetup setup = getOrInitialize(sessionId);
        setup.setDurationHours(durationHours);
        setup.setBlueprintId("keb-2025");
        setup.setTrackId(trackId);
        setup.setCategoryOverridesJson(serialize(categoryOverrides == null
                ? categoryDefaults(raceBlueprintService.getRace(durationHours))
                : categoryOverrides));
        return raceSetupRepository.save(setup);
    }

    public JsonNode categoryOverrides(RaceSetup setup) {
        try {
            return objectMapper.readTree(setup.getCategoryOverridesJson());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored category overrides", e);
        }
    }

    private JsonNode categoryDefaults(JsonNode race) {
        JsonNode mandatory = race.path("mandatoryPitStops");
        JsonNode stint = race.path("stintMinutes");
        return objectMapper.valueToTree(Map.of(
                    "PRO", Map.of(
                            "mandatoryStops", mandatory.path("PRO").asInt(),
                            "maxStintMinutes", stint.path("max").asInt(),
                            "firstStintMaxMinutes", stint.path("firstStintMax").path("PRO").isMissingNode()
                                    ? stint.path("max").asInt()
                                    : stint.path("firstStintMax").path("PRO").asInt()),
                    "GOLD", Map.of(
                            "mandatoryStops", mandatory.path("GOLD").asInt(),
                            "maxStintMinutes", stint.path("max").asInt(),
                            "firstStintMaxMinutes", stint.path("firstStintMax").path("GOLD").isMissingNode()
                                    ? stint.path("max").asInt()
                                    : stint.path("firstStintMax").path("GOLD").asInt()),
                    "SILVER", Map.of(
                            "mandatoryStops", mandatory.path("SILVER").asInt(),
                            "maxStintMinutes", stint.path("max").asInt(),
                            "firstStintMaxMinutes", stint.path("firstStintMax").path("SILVER").isMissingNode()
                                    ? stint.path("max").asInt()
                                    : stint.path("firstStintMax").path("SILVER").asInt())
            ));
    }

    private String serialize(JsonNode value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Category overrides must be valid JSON", e);
        }
    }
}
