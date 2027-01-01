package com.karttracker.racesetup.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.karttracker.racesetup.model.RaceSetup;
import com.karttracker.racesetup.service.RaceBlueprintService;
import com.karttracker.racesetup.service.RaceSetupService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/internal")
public class InternalRaceSetupController {

    private final RaceSetupService raceSetupService;
    private final RaceBlueprintService raceBlueprintService;

    public InternalRaceSetupController(
            RaceSetupService raceSetupService,
            RaceBlueprintService raceBlueprintService
    ) {
        this.raceSetupService = raceSetupService;
        this.raceBlueprintService = raceBlueprintService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @GetMapping("/race-setups/blueprints")
    public JsonNode getBlueprints() {
        return raceBlueprintService.getDocument();
    }

    @GetMapping("/race-setups/{sessionId}")
    public ResponseEntity<SetupResponse> getSetup(@PathVariable String sessionId) {
        return raceSetupService.find(sessionId)
                .map(this::toResponse)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/race-setups/{sessionId}/initialize")
    public SetupResponse initialize(
            @PathVariable String sessionId,
            @RequestBody(required = false) InitializeRequest request
    ) {
        Integer durationHours = request == null ? null : request.durationHours();
        boolean useBlueprint = request != null && request.useBlueprint();
        return toResponse(raceSetupService.initialize(sessionId, durationHours, useBlueprint));
    }

    @PutMapping("/race-setups/{sessionId}")
    public SetupResponse update(
            @PathVariable String sessionId,
            @RequestBody UpdateRequest request
    ) {
        return toResponse(raceSetupService.update(
                sessionId,
                request.durationHours(),
                request.categoryOverrides(),
                request.trackId(),
                request.useBlueprint()));
    }

    @DeleteMapping("/race-setups/{sessionId}")
    public ResponseEntity<Void> delete(@PathVariable String sessionId) {
        raceSetupService.delete(sessionId);
        return ResponseEntity.noContent().build();
    }

    private SetupResponse toResponse(RaceSetup setup) {
        boolean useBlueprint = "keb-2025".equals(setup.getBlueprintId());
        JsonNode blueprint = useBlueprint
                ? raceBlueprintService.getRace(setup.getDurationHours())
                : NullNode.instance;
        return new SetupResponse(
                setup.getSessionId(),
                setup.getDurationHours(),
                setup.getBlueprintId(),
                setup.getTrackId(),
                blueprint,
                raceBlueprintService.getDocument().path("tracks"),
                raceSetupService.categoryOverrides(setup));
    }

    public record InitializeRequest(Integer durationHours, boolean useBlueprint) { }

    public record UpdateRequest(
            Integer durationHours,
            JsonNode categoryOverrides,
            String trackId,
            boolean useBlueprint
    ) { }

    public record SetupResponse(
            String sessionId,
            int durationHours,
            String blueprintId,
            String trackId,
            JsonNode blueprint,
            JsonNode tracks,
            JsonNode categoryOverrides
    ) { }
}
