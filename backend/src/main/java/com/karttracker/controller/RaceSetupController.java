package com.karttracker.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.RaceSetupClient;
import com.karttracker.service.KebBlueprintEligibility;
import com.karttracker.model.RaceSession;
import com.karttracker.config.AuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class RaceSetupController {

    private final RaceSessionRepository raceSessionRepository;
    private final RaceSetupClient raceSetupClient;

    @GetMapping("/api/races/blueprints")
    public JsonNode getBlueprintDocument() {
        return raceSetupClient.getBlueprintDocument();
    }

    @GetMapping("/api/sessions/{id}/setup")
    public ResponseEntity<?> getSetup(
            @PathVariable String id,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        RaceSession session = raceSessionRepository.findByIdAndOwnerId(id, accountId).orElse(null);
        if (session == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(raceSetupClient.getOrInitializeSetup(
                id, KebBlueprintEligibility.matches(session.getOriginalPageUrl())));
    }

    @PutMapping("/api/sessions/{id}/setup")
    public ResponseEntity<?> updateSetup(
            @PathVariable String id,
            @RequestBody UpdateRaceSetupRequest request,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        RaceSession session = raceSessionRepository.findByIdAndOwnerId(id, accountId).orElse(null);
        if (session == null) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok(raceSetupClient.update(
                    id,
                    new RaceSetupClient.UpdateRequest(
                            request.durationHours(),
                            request.categoryOverrides(),
                            request.trackId(),
                            KebBlueprintEligibility.matches(session.getOriginalPageUrl()))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    public record UpdateRaceSetupRequest(
            Integer durationHours,
            JsonNode categoryOverrides,
            String trackId) {}
}
