package com.karttracker.model;

import java.time.Instant;

public record EntitlementCheck(
        boolean allowed,
        String reason,
        String plan,
        Instant validUntil,
        Integer sessionsRemaining) {}
