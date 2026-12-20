package com.karttracker.dto;

import java.time.Instant;

public record LaneQueueKartDto(
        Long id,
        String lastTeamName,
        String lastTransponderNumber,
        String laneName,
        boolean available,
        boolean inBox,
        Instant queuedAt
) {}
