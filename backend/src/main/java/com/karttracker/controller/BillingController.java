package com.karttracker.controller;

import com.karttracker.config.AuthFilter;
import com.karttracker.model.Account;
import com.karttracker.model.EntitlementCheck;
import com.karttracker.repository.AccountRepository;
import com.karttracker.service.EntitlementService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class BillingController {
    private final EntitlementService entitlementService;
    private final AccountRepository accountRepository;

    @PostMapping("/billing/webhook")
    public ResponseEntity<?> webhook() {
        return ResponseEntity.status(501).body(Map.of("error", "Billing provider webhook is disabled"));
    }

    @PostMapping("/admin/users/{id}/entitlement")
    public ResponseEntity<?> grant(
            @PathVariable String id,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId,
            @RequestBody GrantRequest request) {
        Account admin = accountRepository.findById(accountId).orElse(null);
        if (admin == null || admin.getRole() != Account.Role.ADMIN) {
            return ResponseEntity.status(403).build();
        }
        return ResponseEntity.ok(entitlementService.grant(
                id, request.plan(), request.validUntil(), request.sessionLimit(), request.note()));
    }

    @PostMapping("/admin/users/{id}/entitlement/revoke")
    public ResponseEntity<?> revoke(
            @PathVariable String id,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        Account admin = accountRepository.findById(accountId).orElse(null);
        if (admin == null || admin.getRole() != Account.Role.ADMIN) {
            return ResponseEntity.status(403).build();
        }
        entitlementService.revoke(id);
        return ResponseEntity.noContent().build();
    }

    public record GrantRequest(String plan, Instant validUntil, Integer sessionLimit, String note) {}
}
