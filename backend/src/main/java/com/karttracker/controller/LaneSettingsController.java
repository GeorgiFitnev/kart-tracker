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
            @RequestParam(required = false) String sessionId,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        String resolved = resolveSessionId(sessionId, accountId);
        return laneQueueService.getQueueKartsForAccount(accountId, resolved);
    }

    @PostMapping("/queue")
    public ResponseEntity<?> addKartToQueue(
            @RequestBody LaneKartRequest request,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        try {
            String resolved = resolveSessionId(request.sessionId(), accountId);
            return ResponseEntity.ok(laneQueueService.addKartForAccount(accountId, resolved, request.laneName()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/queue/{id}")
    public ResponseEntity<?> removeKartFromQueue(
            @PathVariable Long id,
            @RequestParam(required = false) String sessionId,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        try {
            String resolved = resolveSessionId(sessionId, accountId);
            laneQueueService.removeAvailableKart(id, accountId, resolved);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/reset")
    public ResponseEntity<?> resetKarts(
            @RequestParam(defaultValue = "3") int kartsPerLine,
            @RequestParam(required = false) String sessionId,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        try {
            String resolved = resolveSessionId(sessionId, accountId);
            if (resolved == null) return ResponseEntity.badRequest().body(Map.of("error", "No active session"));
            laneQueueService.resetForSession(resolved, kartsPerLine);
            return ResponseEntity.ok(Map.of("sessionId", resolved, "kartsPerLine", kartsPerLine));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private String resolveSessionId(String sessionId, String accountId) {
        if (sessionId != null && !sessionId.isBlank()) {
            if (raceSessionRepository.findByIdAndOwnerId(sessionId, accountId).isPresent()) return sessionId;
            throw new IllegalArgumentException("Session not found");
        }
        return raceSessionRepository
                .findByOwnerIdAndStatus(accountId, com.karttracker.model.RaceSession.SessionStatus.ACTIVE)
                .map(com.karttracker.model.RaceSession::getId)
                .orElse(null);
    }

    public record LaneSettingsRequest(List<String> lanes) {}
    public record LaneKartRequest(String laneName, String sessionId) {
        public LaneKartRequest(String laneName) {
            this(laneName, null);
        }
    }
}
