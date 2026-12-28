package com.karttracker.controller;

import com.karttracker.config.AuthFilter;
import com.karttracker.model.Account;
import com.karttracker.repository.AccountRepository;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.AdjustedStandingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/timing")
@RequiredArgsConstructor
public class AdjustedStandingsController {

    private final AdjustedStandingsService adjustedStandingsService;
    private final RaceSessionRepository raceSessionRepository;
    private final AccountRepository accountRepository;

    @GetMapping("/{sessionId}/adjusted-standings")
    public ResponseEntity<?> getAdjustedStandings(
            @PathVariable String sessionId,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) return ResponseEntity.notFound().build();
        try {
            return ResponseEntity.ok(adjustedStandingsService.getStandings(sessionId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/{sessionId}/adjusted-standings/settings")
    public ResponseEntity<?> updateSettings(
            @PathVariable String sessionId,
            @RequestBody SettingsRequest request,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) return ResponseEntity.notFound().build();
        try {
            return ResponseEntity.ok(adjustedStandingsService.updateSettings(
                    sessionId,
                    new AdjustedStandingsService.SettingsUpdate(
                            request.pitCostMode(),
                            request.pitCostOverrideSeconds(),
                            request.referenceLapMode(),
                            request.manualReferenceLapMs())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private boolean canReadSession(String sessionId, String accountId) {
        boolean admin = accountRepository.findById(accountId)
                .map(Account::getRole)
                .map(role -> role == Account.Role.ADMIN)
                .orElse(false);
        return admin
                ? raceSessionRepository.findById(sessionId).isPresent()
                : raceSessionRepository.findByIdAndOwnerId(sessionId, accountId).isPresent();
    }

    public record SettingsRequest(
            String pitCostMode,
            Integer pitCostOverrideSeconds,
            String referenceLapMode,
            Long manualReferenceLapMs
    ) { }
}
