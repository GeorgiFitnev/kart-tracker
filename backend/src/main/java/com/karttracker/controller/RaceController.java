package com.karttracker.controller;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.LiveTimingService;
import com.karttracker.service.TimingSourceDetector;
import com.karttracker.service.RaceSetupClient;
import com.karttracker.service.KebBlueprintEligibility;
import com.karttracker.config.AuthFilter;
import com.karttracker.repository.AccountRepository;
import com.karttracker.model.Account;
import com.karttracker.service.EntitlementService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class RaceController {

    private final LiveTimingService liveTimingService;
    private final RaceSessionRepository sessionRepository;
    private final RaceSetupClient raceSetupClient;
    private final AccountRepository accountRepository;
    private final EntitlementService entitlementService;

    @GetMapping
    public List<RaceSession> listSessions(@RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        return liveTimingService.getSessions(accountId);
    }

    @GetMapping("/active")
    public ResponseEntity<RaceSession> getActiveSession(
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        return liveTimingService.getActiveSession(accountId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    public ResponseEntity<RaceSession> getSession(
            @PathVariable String id,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        boolean admin = accountRepository.findById(accountId)
                .map(Account::getRole).map(role -> role == Account.Role.ADMIN).orElse(false);
        return (admin ? sessionRepository.findById(id) : sessionRepository.findByIdAndOwnerId(id, accountId))
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/start")
    public ResponseEntity<?> startSession(
            @RequestBody StartSessionRequest req,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        try {
            TimingSourceDetector.detect(req.timingUrl());
            Account account = accountRepository.findById(accountId).orElse(null);
            if (account != null) {
                var check = entitlementService.check(account);
                if (!check.allowed()) {
                    return ResponseEntity.status(402).body(Map.of(
                            "code", "SUBSCRIPTION_REQUIRED",
                            "reason", check.reason()));
                }
            }
            RaceSession session = liveTimingService.startSession(
                    accountId,
                    req.kartNumber(),
                    req.sessionName(),
                    req.timingUrl()
            );
            if (KebBlueprintEligibility.matches(req.timingUrl())) {
                raceSetupClient.initialize(session.getId(), req.raceDurationHours(), true);
            }
            if (account != null) entitlementService.countSession(account);
            return ResponseEntity.ok(session);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    @PostMapping("/{id}/finish")
    public ResponseEntity<Map<String, String>> finishSession(
            @PathVariable String id,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (sessionRepository.findByIdAndOwnerId(id, accountId).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        liveTimingService.finishSession(id);
        return ResponseEntity.ok(Map.of("status", "finished", "sessionId", id));
    }

    public record StartSessionRequest(
            String kartNumber,
            String sessionName,
            String timingSource,
            String timingUrl,
            Integer raceDurationHours
    ) {}
}
