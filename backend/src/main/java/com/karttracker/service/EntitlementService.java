package com.karttracker.service;

import com.karttracker.model.Account;
import com.karttracker.model.Entitlement;
import com.karttracker.model.EntitlementCheck;
import com.karttracker.repository.EntitlementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class EntitlementService {
    private final EntitlementRepository entitlementRepository;

    @Value("${karttracker.billing.enforced:false}")
    private boolean enforced;

    public EntitlementCheck check(Account account) {
        if (account.getRole() == Account.Role.ADMIN) {
            return new EntitlementCheck(true, "OK", "ADMIN", null, null);
        }
        if (!enforced) {
            return new EntitlementCheck(true, "OK", "UNLIMITED", null, null);
        }
        Entitlement e = entitlementRepository.findById(account.getId()).orElse(null);
        if (e == null || !"ACTIVE".equalsIgnoreCase(e.getStatus())) {
            return new EntitlementCheck(false, "NO_PLAN", null, null, null);
        }
        Instant now = Instant.now();
        if (e.getValidUntil() != null && e.getValidUntil().isBefore(now)) {
            return new EntitlementCheck(false, "EXPIRED", e.getPlan(), e.getValidUntil(), 0);
        }
        int limit = e.getSessionLimit() == null ? Integer.MAX_VALUE : e.getSessionLimit();
        int used = e.getSessionsUsed() == null ? 0 : e.getSessionsUsed();
        if (used >= limit) {
            return new EntitlementCheck(false, "LIMIT_REACHED", e.getPlan(), e.getValidUntil(), 0);
        }
        int remaining = limit == Integer.MAX_VALUE ? null : limit - used;
        return new EntitlementCheck(true, "OK", e.getPlan(), e.getValidUntil(), remaining);
    }

    @Transactional
    public void countSession(Account account) {
        if (!enforced || account.getRole() == Account.Role.ADMIN) return;
        Entitlement e = entitlementRepository.findById(account.getId()).orElse(null);
        if (e != null) {
            e.setSessionsUsed((e.getSessionsUsed() == null ? 0 : e.getSessionsUsed()) + 1);
            entitlementRepository.save(e);
        }
    }

    @Transactional
    public Entitlement grant(String userId, String plan, Instant validUntil, Integer sessionLimit, String note) {
        Entitlement e = Entitlement.builder()
                .userId(userId).plan(plan).status("ACTIVE").validFrom(Instant.now())
                .validUntil(validUntil).sessionLimit(sessionLimit).sessionsUsed(0)
                .source(Entitlement.Source.MANUAL).note(note).build();
        return entitlementRepository.save(e);
    }

    @Transactional
    public void revoke(String userId) {
        entitlementRepository.findById(userId).ifPresent(e -> {
            e.setStatus("REVOKED");
            entitlementRepository.save(e);
        });
    }
}
