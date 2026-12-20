package com.karttracker.dto;

import java.util.List;

public record LapComparisonDto(
        boolean supported,
        String categoryColor,
        String categoryLabel,
        boolean ownFastestInCategory,
        int requestedTopCount,
        int competitorsIncluded,
        Long ownLastLapMs,
        Long referenceAverageLapMs,
        Long deltaMs,
        List<CompetitorLap> competitors
) {
    public record CompetitorLap(String kartNumber, String teamName, Long lapTimeMs) {}
}
