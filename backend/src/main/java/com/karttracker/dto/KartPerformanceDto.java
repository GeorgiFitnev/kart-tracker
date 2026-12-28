package com.karttracker.dto;

public record KartPerformanceDto(
        Long laneKartId,
        long averageLapTimeMs,
        int latestStintLapCount
) {}
