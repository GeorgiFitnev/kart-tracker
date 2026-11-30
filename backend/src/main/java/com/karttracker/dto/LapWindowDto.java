package com.karttracker.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class LapWindowDto {
    private String kartNumber;
    private String sessionId;
    private Long pitStopId;
    private Integer pitEntryLap;

    // Pre-pit window
    private List<LapDto> prePitLaps;
    private Long prePitAvgMs;
    private String prePitAvgFormatted;

    // Pit lap itself
    private LapDto pitLap;

    // Post-pit window
    private List<LapDto> postPitLaps;
    private Long postPitAvgMs;
    private String postPitAvgFormatted;

    // Delta: positive = slower after pit, negative = faster after pit
    private Long deltaMs;
    private String deltaFormatted;

    @Data
    @Builder
    public static class LapDto {
        private Integer lapNumber;
        private Long lapTimeMs;
        private String lapTimeFormatted;
        private boolean pitLap;
    }
}
