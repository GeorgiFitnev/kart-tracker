package com.karttracker.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.model.RaceSetup;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.RaceBlueprintService;
import com.karttracker.service.RaceSetupService;
import com.karttracker.config.AuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class RaceSetupController {

    private final RaceSessionRepository raceSessionRepository;
    private final RaceSetupService raceSetupService;
    private final RaceBlueprintService raceBlueprintService;

    @GetMapping("/api/races/blueprints")
    public JsonNode getBlueprintDocument() {
        return raceBlueprintService.getDocument();
    }

    @GetMapping("/api/sessions/{id}/setup")
    public ResponseEntity<?> getSetup(
            @PathVariable String id,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (raceSessionRepository.findByIdAndOwnerId(id, accountId).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(toDto(raceSetupService.getOrInitialize(id)));
    }

    @PutMapping("/api/sessions/{id}/setup")
    public ResponseEntity<?> updateSetup(
            @PathVariable String id,
            @RequestBody UpdateRaceSetupRequest request,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (raceSessionRepository.findByIdAndOwnerId(id, accountId).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok(toDto(raceSetupService.update(
                    id, request.durationHours(), request.categoryOverrides(), request.trackId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private RaceSetupDto toDto(RaceSetup setup) {
        JsonNode race = raceBlueprintService.getRace(setup.getDurationHours());
        return new RaceSetupDto(
                setup.getSessionId(),
                setup.getDurationHours(),
                setup.getBlueprintId(),
                setup.getTrackId(),
                race,
                raceBlueprintService.getDocument().path("tracks"),
                raceSetupService.categoryOverrides(setup));
    }

    public record UpdateRaceSetupRequest(
            Integer durationHours,
            JsonNode categoryOverrides,
            String trackId) {}

    public record RaceSetupDto(
            String sessionId,
            int durationHours,
            String blueprintId,
            String trackId,
            JsonNode blueprint,
            JsonNode tracks,
            JsonNode categoryOverrides) {}
}
