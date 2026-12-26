package com.karttracker.controller;

import com.karttracker.dto.LaneQueueKartDto;
import com.karttracker.service.LaneQueueService;
import com.karttracker.service.LaneSettingsService;
import com.karttracker.repository.RaceSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/lanes")
@RequiredArgsConstructor
public class LaneSettingsController {

    private final LaneSettingsService laneSettingsService;
    private final LaneQueueService laneQueueService;
    private final RaceSessionRepository raceSessionRepository;

    @GetMapping
    public List<String> getLaneNames() {
        return laneSettingsService.getLaneNames();
    }

    @PutMapping
    public ResponseEntity<?> replaceLaneNames(@RequestBody LaneSettingsRequest request) {
        try {
            return ResponseEntity.ok(laneSettingsService.replaceLaneNames(request.lanes()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/queue")
    public List<LaneQueueKartDto> getQueueKarts() {
        return raceSessionRepository.findByStatus(com.karttracker.model.RaceSession.SessionStatus.ACTIVE)
                .map(session -> laneQueueService.getQueueKarts(session.getId()))
                .orElseGet(List::of);
    }

    @PostMapping("/queue")
    public ResponseEntity<?> addKartToQueue(@RequestBody LaneKartRequest request) {
        try {
            var session = raceSessionRepository.findByStatus(com.karttracker.model.RaceSession.SessionStatus.ACTIVE);
            if (session.isPresent()) {
                return ResponseEntity.ok(laneQueueService.addKart(session.get().getId(), request.laneName()));
            }
            return ResponseEntity.ok(laneQueueService.addKart(request.laneName()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/queue/{id}")
    public ResponseEntity<?> removeKartFromQueue(@PathVariable Long id) {
        try {
            laneQueueService.removeAvailableKart(id);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    public record LaneSettingsRequest(List<String> lanes) {}
    public record LaneKartRequest(String laneName) {}
}
