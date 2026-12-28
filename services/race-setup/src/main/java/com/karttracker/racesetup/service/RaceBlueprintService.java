package com.karttracker.racesetup.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

@Service
public class RaceBlueprintService {

    private final ObjectMapper objectMapper;
    private JsonNode document;

    public RaceBlueprintService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    void load() {
        try (var input = new ClassPathResource("blueprints/keb-2025.json").getInputStream()) {
            document = objectMapper.readTree(input);
            validate();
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

    public int getDefaultDurationHours() {
        return document.path("races").get(0).path("durationHours").asInt();
    }

    public JsonNode getRace(int durationHours) {
        for (JsonNode race : document.path("races")) {
            if (race.path("durationHours").asInt(-1) == durationHours) return race;
        }
        throw new IllegalArgumentException("No blueprint exists for " + durationHours + " hours");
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
