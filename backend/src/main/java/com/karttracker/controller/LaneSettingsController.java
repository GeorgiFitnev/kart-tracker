package com.karttracker.controller;

import com.karttracker.dto.LaneQueueKartDto;
import com.karttracker.service.LaneQueueService;
import com.karttracker.service.LaneSettingsService;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.config.AuthFilter;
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
    public List<String> getLaneNames(
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        return laneSettingsService.getLaneNames(accountId);
    }

    @PutMapping
    public ResponseEntity<?> replaceLaneNames(
            @RequestBody LaneSettingsRequest request,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        try {
            return ResponseEntity.ok(laneSettingsService.replaceLaneNames(accountId, request.lanes()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/queue")
    public List<LaneQueueKartDto> getQueueKarts(
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        String sessionId = raceSessionRepository
                .findByOwnerIdAndStatus(accountId, com.karttracker.model.RaceSession.SessionStatus.ACTIVE)
                .map(session -> session.getId()).orElse(null);
        return laneQueueService.getQueueKartsForAccount(accountId, sessionId);
    }

    @PostMapping("/queue")
    public ResponseEntity<?> addKartToQueue(
            @RequestBody LaneKartRequest request,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        try {
            String sessionId = raceSessionRepository
                    .findByOwnerIdAndStatus(accountId, com.karttracker.model.RaceSession.SessionStatus.ACTIVE)
                    .map(session -> session.getId()).orElse(null);
            return ResponseEntity.ok(laneQueueService.addKartForAccount(accountId, sessionId, request.laneName()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/queue/{id}")
    public ResponseEntity<?> removeKartFromQueue(
            @PathVariable Long id,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        try {
            String sessionId = raceSessionRepository
                    .findByOwnerIdAndStatus(accountId, com.karttracker.model.RaceSession.SessionStatus.ACTIVE)
                    .map(session -> session.getId()).orElse(null);
            laneQueueService.removeAvailableKart(id, accountId, sessionId);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    public record LaneSettingsRequest(List<String> lanes) {}
    public record LaneKartRequest(String laneName) {}
}
