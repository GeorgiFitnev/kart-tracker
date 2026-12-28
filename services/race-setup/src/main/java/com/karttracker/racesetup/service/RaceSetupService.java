package com.karttracker.racesetup.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.racesetup.model.RaceSetup;
import com.karttracker.racesetup.repository.RaceSetupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;

@Service
public class RaceSetupService {

    private static final String BLUEPRINT_ID = "keb-2025";

    private final RaceSetupRepository repository;
    private final RaceBlueprintService blueprintService;
    private final ObjectMapper objectMapper;

    public RaceSetupService(
            RaceSetupRepository repository,
            RaceBlueprintService blueprintService,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.blueprintService = blueprintService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public Optional<RaceSetup> find(String sessionId) {
        return repository.findById(sessionId);
    }

    @Transactional
    public RaceSetup getOrInitialize(String sessionId) {
        return repository.findById(sessionId)
                .orElseGet(() -> initialize(sessionId, blueprintService.getDefaultDurationHours()));
    }

    @Transactional
    public RaceSetup initialize(String sessionId, Integer durationHours) {
        Optional<RaceSetup> existing = repository.findById(sessionId);
        if (existing.isPresent()) return existing.get();
        int duration = durationHours == null ? blueprintService.getDefaultDurationHours() : durationHours;
        JsonNode race = blueprintService.getRace(duration);
        RaceSetup setup = new RaceSetup(
                sessionId,
                duration,
                BLUEPRINT_ID,
                serialize(categoryDefaults(race)),
                null);
        return repository.save(setup);
    }

    @Transactional
    public RaceSetup update(
            String sessionId,
            Integer durationHours,
            JsonNode categoryOverrides,
            String trackId
    ) {
        if (durationHours == null) {
            throw new IllegalArgumentException("Race duration is required");
        }
        JsonNode race = blueprintService.getRace(durationHours);
        RaceSetup setup = repository.findById(sessionId)
                .orElseGet(() -> initialize(sessionId, durationHours));
        setup.setDurationHours(durationHours);
        setup.setBlueprintId(BLUEPRINT_ID);
        setup.setTrackId(trackId);
        setup.setCategoryOverridesJson(serialize(categoryOverrides == null
                ? categoryDefaults(race)
                : categoryOverrides));
        return repository.save(setup);
    }

    public JsonNode categoryOverrides(RaceSetup setup) {
        try {
            return objectMapper.readTree(setup.getCategoryOverridesJson());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored category overrides", e);
        }
    }

    public void delete(String sessionId) {
        repository.deleteById(sessionId);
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
