package com.karttracker.controller;

import com.karttracker.config.AuthFilter;
import com.karttracker.model.Account;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.AccountRepository;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.LiveTimingService;
import com.karttracker.service.SseEmitterService;
import com.karttracker.service.DataCleanupService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AccountRepository accountRepository;
    private final RaceSessionRepository raceSessionRepository;
    private final LapRepository lapRepository;
    private final LiveTimingService liveTimingService;
    private final SseEmitterService sseEmitterService;
    private final DataCleanupService dataCleanupService;

    @GetMapping("/sessions/active-now")
    public ResponseEntity<?> activeNow(
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!isAdmin(accountId)) return ResponseEntity.status(403).build();
        List<Map<String, Object>> active = raceSessionRepository
                .findAllByStatus(RaceSession.SessionStatus.ACTIVE).stream()
                .filter(session -> isCurrentlyUsing(session))
                .map(session -> {
                    Account owner = session.getOwnerId() == null ? null
                            : accountRepository.findById(session.getOwnerId()).orElse(null);
                    Map<String, Object> row = new java.util.HashMap<>();
                    row.put("sessionId", session.getId());
                    row.put("email", owner == null ? "Legacy session" : owner.getEmail());
                    row.put("sessionName", session.getName());
                    row.put("transponder", session.getKartNumber());
                    row.put("provider", session.getTimingSource().name());
                    row.put("startedAt", session.getStartedAt());
                    row.put("lastActivityAt", session.getLastActivityAt());
                    row.put("connectedBrowsers", sseEmitterService.emitterCount(session.getId()));
                    row.put("lapCount", lapRepository.findBySessionIdOrderByLapNumberAsc(session.getId()).size());
                    return row;
                }).toList();
        return ResponseEntity.ok(active);
    }

    @GetMapping("/sessions")
    public ResponseEntity<?> sessions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String status,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!isAdmin(accountId)) return ResponseEntity.status(403).build();
        List<RaceSession> sessions = status == null || status.isBlank()
                ? raceSessionRepository.findAll(PageRequest.of(page, size)).getContent()
                : raceSessionRepository.findAllByStatus(RaceSession.SessionStatus.valueOf(status.toUpperCase()));
        return ResponseEntity.ok(sessions);
    }

    @GetMapping("/users")
    public ResponseEntity<?> users(
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!isAdmin(accountId)) return ResponseEntity.status(403).build();
        return ResponseEntity.ok(accountRepository.findAll());
    }

    @PostMapping("/sessions/{id}/terminate")
    public ResponseEntity<?> terminate(
            @PathVariable String id,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!isAdmin(accountId)) return ResponseEntity.status(403).build();
        if (raceSessionRepository.findById(id).isEmpty()) return ResponseEntity.notFound().build();
        liveTimingService.finishSession(id);
        return ResponseEntity.ok(Map.of("status", "terminated", "sessionId", id));
    }

    @GetMapping("/cleanup/status")
    public ResponseEntity<?> cleanupStatus(
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!isAdmin(accountId)) return ResponseEntity.status(403).build();
        return ResponseEntity.ok(dataCleanupService.status());
    }

    @PostMapping("/cleanup/run")
    public ResponseEntity<?> cleanupRun(
            @RequestParam(defaultValue = "true") boolean dryRun,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!isAdmin(accountId)) return ResponseEntity.status(403).build();
        return ResponseEntity.ok(dataCleanupService.run(dryRun));
    }

    private boolean isAdmin(String accountId) {
        return accountRepository.findById(accountId)
                .map(Account::getRole)
                .map(role -> role == Account.Role.ADMIN)
                .orElse(false);
    }

    private boolean isCurrentlyUsing(RaceSession session) {
        Instant now = Instant.now();
        Instant lastActivity = session.getLastActivityAt();
        return sseEmitterService.emitterCount(session.getId()) > 0
                || (lastActivity != null && lastActivity.isAfter(now.minusSeconds(300)));
    }
}
