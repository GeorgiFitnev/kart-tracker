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
    private static final String MANUAL_SETUP_ID = "manual";
    private static final int DEFAULT_MANUAL_DURATION_HOURS = 6;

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
        return getOrInitialize(sessionId, true);
    }

    @Transactional
    public RaceSetup getOrInitialize(String sessionId, boolean useBlueprint) {
        return repository.findById(sessionId)
                .map(existing -> useBlueprint || !BLUEPRINT_ID.equals(existing.getBlueprintId())
                        ? existing
                        : convertToManualSetup(existing))
                .orElseGet(() -> initialize(sessionId, null, useBlueprint));
    }

    @Transactional
    public RaceSetup initialize(String sessionId, Integer durationHours) {
        return initialize(sessionId, durationHours, true);
    }

    @Transactional
    public RaceSetup initialize(String sessionId, Integer durationHours, boolean useBlueprint) {
        Optional<RaceSetup> existing = repository.findById(sessionId);
        if (existing.isPresent()) {
            RaceSetup setup = existing.get();
            if (!useBlueprint && BLUEPRINT_ID.equals(setup.getBlueprintId())) {
                return convertToManualSetup(setup);
            }
            return setup;
        }
        if (!useBlueprint) {
            int duration = durationHours == null ? DEFAULT_MANUAL_DURATION_HOURS : durationHours;
            validateManualDuration(duration);
            return repository.save(new RaceSetup(
                    sessionId,
                    duration,
                    MANUAL_SETUP_ID,
                    serialize(manualCategoryDefaults()),
                    null));
        }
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
        return update(sessionId, durationHours, categoryOverrides, trackId, true);
    }

    @Transactional
    public RaceSetup update(
            String sessionId,
            Integer durationHours,
            JsonNode categoryOverrides,
            String trackId,
            boolean useBlueprint
    ) {
        if (durationHours == null) {
            throw new IllegalArgumentException("Race duration is required");
        }
        Optional<RaceSetup> existing = repository.findById(sessionId);
        if (!useBlueprint || existing
                .map(setup -> MANUAL_SETUP_ID.equals(setup.getBlueprintId()))
                .orElse(false)) {
            validateManualDuration(durationHours);
            RaceSetup setup = existing
                    .orElseGet(() -> initialize(sessionId, durationHours, false));
            if (BLUEPRINT_ID.equals(setup.getBlueprintId())) {
                setup = convertToManualSetup(setup);
            }
            setup.setDurationHours(durationHours);
            setup.setBlueprintId(MANUAL_SETUP_ID);
            setup.setTrackId(trackId);
            setup.setCategoryOverridesJson(serialize(categoryOverrides == null
                    ? manualCategoryDefaults()
                    : categoryOverrides));
            return repository.save(setup);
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

    private RaceSetup convertToManualSetup(RaceSetup setup) {
        setup.setBlueprintId(MANUAL_SETUP_ID);
        setup.setTrackId(null);
        setup.setCategoryOverridesJson(serialize(manualCategoryDefaults()));
        return repository.save(setup);
    }

    private JsonNode manualCategoryDefaults() {
        return objectMapper.valueToTree(Map.of(
                "PRO", Map.of("mandatoryStops", 0, "maxStintMinutes", 0, "firstStintMaxMinutes", 0),
                "GOLD", Map.of("mandatoryStops", 0, "maxStintMinutes", 0, "firstStintMaxMinutes", 0),
                "SILVER", Map.of("mandatoryStops", 0, "maxStintMinutes", 0, "firstStintMaxMinutes", 0)));
    }

    private void validateManualDuration(int durationHours) {
        if (durationHours < 1 || durationHours > 48) {
            throw new IllegalArgumentException("Manual race duration must be between 1 and 48 hours.");
        }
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
