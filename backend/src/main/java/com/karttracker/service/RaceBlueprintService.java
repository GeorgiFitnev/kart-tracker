package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RaceBlueprintService {

    private final ObjectMapper objectMapper;
    private JsonNode document;

    @PostConstruct
    void load() {
        try {
            document = objectMapper.readTree(new ClassPathResource("blueprints/keb-2025.json").getInputStream());
            validate();
            log.info("Loaded KEB race blueprint with {} race durations",
                    document.path("races").size());
        } catch (IOException e) {
            throw new IllegalStateException("Could not load KEB race blueprint", e);
        }
    }

    public JsonNode getDocument() {
        return document;
    }

    public List<JsonNode> getRaceDurations() {
        List<JsonNode> result = new ArrayList<>();
        Iterator<JsonNode> races = document.path("races").elements();
        while (races.hasNext()) result.add(races.next());
        return result;
    }

    public JsonNode getRace(int durationHours) {
        for (JsonNode race : document.path("races")) {
            if (race.path("durationHours").asInt(-1) == durationHours) return race;
        }
        throw new IllegalArgumentException("No blueprint exists for " + durationHours + " hours");
    }

    public boolean exists(int durationHours) {
        return document.path("races").findValues("durationHours").stream()
                .anyMatch(value -> value.asInt(-1) == durationHours);
    }

    private void validate() {
        if (!document.isObject()) throw new IllegalStateException("KEB blueprint must be a JSON object");
        if (!document.path("races").isArray() || document.path("races").isEmpty()) {
            throw new IllegalStateException("KEB blueprint must contain races");
        }
        for (JsonNode race : document.path("races")) {
            int duration = race.path("durationHours").asInt(-1);
            if (duration <= 0) throw new IllegalStateException("Blueprint race has invalid duration");
            if (!race.path("mandatoryPitStops").isObject()
                    || !race.path("stintMinutes").isObject()) {
                throw new IllegalStateException("Blueprint " + duration + "h is incomplete");
            }
        }
    }
}
