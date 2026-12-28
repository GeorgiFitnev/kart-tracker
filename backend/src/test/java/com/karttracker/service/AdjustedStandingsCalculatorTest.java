package com.karttracker.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdjustedStandingsCalculatorTest {

    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");

    @Test
    void adjustsTheExampleByPitTimeAndReversesRawOrder() {
        var result = calculate(List.of(
                team("A", "PRO", 60, 1),
                team("B", "PRO", 58, 2)), config(false, Map.of(), "all", "A", 53_000L));

        assertEquals(List.of("B", "A"), result.rows().stream()
                .map(AdjustedStandingsCalculator.Row::transponder).toList());
        var teamA = result.rows().get(1);
        assertEquals(1, teamA.rawPosition());
        assertEquals(2, teamA.adjustedPosition());
        assertEquals(29.0, teamA.adjustedGapToLeaderSeconds());
        assertEquals(0.0, result.rows().get(0).adjustedGapToLeaderSeconds());
    }

    @Test
    void equalStopsKeepRawOrderWhenNoTeamIsInTheBox() {
        var result = calculate(List.of(
                team("A", "PRO", 60, 2),
                team("B", "PRO", 58, 2)), config(false, Map.of(), "all", "A", 53_000L));

        assertEquals(List.of("A", "B"), result.rows().stream()
                .map(AdjustedStandingsCalculator.Row::transponder).toList());
        assertEquals(0, result.rows().get(0).positionChange());
        assertEquals(0, result.rows().get(1).positionChange());
    }

    @Test
    void stopsOwedNeverGoesBelowZero() {
        var result = calculate(List.of(
                team("A", "PRO", 60, 3),
                team("B", "PRO", 58, 1)), config(true, Map.of("PRO", 2), "all", "A", 53_000L));

        assertEquals(0, row(result, "A").stopsOwed());
        assertEquals(1, row(result, "B").stopsOwed());
    }

    @Test
    void countsRemainingBoxTimeForAnActiveStop() {
        var inBox = new FieldStateService.FieldParticipant(
                "A", "Team A", "PRO", null, 10, 1, true,
                NOW.minusSeconds(60), List.of());
        var result = calculate(List.of(inBox), config(true, Map.of("PRO", 3), "all", "A", 60_000L));

        assertEquals(1, row(result, "A").stopsMade());
        assertEquals(2, row(result, "A").stopsOwed());
        assertEquals(345.0, row(result, "A").timeOwedSeconds());
    }

    @Test
    void usesCategorySpecificMandatoryStops() {
        var result = calculate(List.of(
                team("A", "PRO", 60, 1),
                team("B", "SILVER", 60, 1)), config(
                true, Map.of("PRO", 2, "SILVER", 4), "all", "A", 60_000L));

        assertEquals(1, row(result, "A").stopsOwed());
        assertEquals(3, row(result, "B").stopsOwed());
    }

    @Test
    void keepsLappedAndZeroLapTeamsInTheFieldOrder() {
        var result = calculate(List.of(
                team("leader", "PRO", 50, 2),
                team("lapped", "PRO", 48, 2),
                team("zero", "PRO", 0, 2)), config(false, Map.of(), "all", "leader", 60_000L));

        assertEquals(List.of("leader", "lapped", "zero"), result.rows().stream()
                .map(AdjustedStandingsCalculator.Row::transponder).toList());
        assertEquals(0, row(result, "zero").laps());
    }

    @Test
    void unknownCategoryUsesTheFieldStopFallbackAndIsMarked() {
        var result = calculate(List.of(
                team("leader", "PRO", 60, 3),
                team("unknown", "A", 58, 1)), config(true, Map.of("PRO", 2), "all", "leader", 53_000L));

        assertTrue(row(result, "unknown").categoryUnknown());
        assertEquals(3, row(result, "unknown").stopsRequired());
        assertEquals(2, row(result, "unknown").stopsOwed());
        assertFalse(row(result, "leader").categoryUnknown());
    }

    @Test
    void categoryScopeExcludesOtherAndUnknownCategories() {
        var result = calculate(List.of(
                team("ours", "PRO", 58, 1),
                team("other", "SILVER", 60, 3),
                team("unclassified", null, 59, 2)), config(
                true, Map.of("PRO", 2, "SILVER", 2), "category", "ours", 53_000L));

        assertEquals(List.of("ours"), result.rows().stream()
                .map(AdjustedStandingsCalculator.Row::transponder).toList());
        assertFalse(result.categoryUnavailable());
    }

    @Test
    void categoryScopeShowsNoOtherTeamsUntilOurCategoryIsKnown() {
        var result = calculate(List.of(
                team("ours", null, 58, 1),
                team("other", "SILVER", 60, 3)), config(
                true, Map.of("SILVER", 2), "category", "ours", 53_000L));

        assertTrue(result.categoryUnavailable());
        assertTrue(result.rows().isEmpty());
    }

    @Test
    void measuredPitCostFallsBackUntilFiveCompletedStopsAndNeverUndercutsMinimum() {
        var fewerThanFive = config(
                false, Map.of(), "all", "A",
                "measured", null, "field", null, List.of(100_000L, 120_000L, 140_000L, 160_000L));
        var fallback = calculate(List.of(team("A", "PRO", 10, 0)), fewerThanFive);
        assertEquals(135.0, fallback.pitCostSeconds());
        assertEquals("MEASURED_FALLBACK_TRACK_MINIMUM", fallback.pitCostSource());

        var fiveStops = config(
                false, Map.of(), "all", "A",
                "measured", null, "field", null,
                List.of(100_000L, 110_000L, 120_000L, 130_000L, 134_000L));
        var measured = calculate(List.of(team("A", "PRO", 10, 0)), fiveStops);
        assertEquals(135.0, measured.pitCostSeconds());
        assertEquals("MEASURED_TRACK_MINIMUM", measured.pitCostSource());
    }

    @Test
    void fieldReferenceRequiresTwentyCleanLapSamples() {
        var samples = java.util.stream.LongStream.range(0, 19)
                .mapToObj(index -> new FieldStateService.CleanLapSample(
                        (int) index + 1, NOW.minusSeconds(index), 60_000L))
                .toList();
        var participant = new FieldStateService.FieldParticipant(
                "A", "Team A", "PRO", null, 10, 0, false, null, samples);
        var result = calculate(List.of(participant), config(false, Map.of(), "all", "A", null));

        assertNull(result.referenceLapMs());
        assertEquals("INSUFFICIENT_SAMPLES", result.referenceLapSource());
        assertEquals(1, result.rows().get(0).adjustedPosition());
    }

    @Test
    void fieldReferenceIsTheMedianOfAtLeastTwentyRecentSamples() {
        var samples = java.util.stream.LongStream.range(0, 20)
                .mapToObj(index -> new FieldStateService.CleanLapSample(
                        (int) index + 1, NOW.minusSeconds(index), index == 19 ? 70_000L : 60_000L))
                .toList();
        var participant = new FieldStateService.FieldParticipant(
                "A", "Team A", "PRO", null, 10, 0, false, null, samples);
        var result = calculate(List.of(participant), config(false, Map.of(), "all", "A", null));

        assertEquals(60_000L, result.referenceLapMs());
        assertEquals("FIELD_MEDIAN", result.referenceLapSource());
        assertEquals(20, result.referenceLapSamples());
    }

    private static AdjustedStandingsCalculator.Result calculate(
            List<FieldStateService.FieldParticipant> field,
            AdjustedStandingsCalculator.Config config
    ) {
        return AdjustedStandingsCalculator.computeAdjustedStandings(field, config);
    }

    private static AdjustedStandingsCalculator.Config config(
            boolean hasSetup,
            Map<String, Integer> mandatoryStops,
            String scope,
            String ourTransponder,
            Long manualReferenceLapMs
    ) {
        return config(
                hasSetup, mandatoryStops, scope, ourTransponder,
                "minimum", null, manualReferenceLapMs == null ? "field" : "manual",
                manualReferenceLapMs, List.of());
    }

    private static AdjustedStandingsCalculator.Config config(
            boolean hasSetup,
            Map<String, Integer> mandatoryStops,
            String scope,
            String ourTransponder,
            String pitCostMode,
            Integer pitCostOverrideSeconds,
            String referenceLapMode,
            Long manualReferenceLapMs,
            List<Long> completedPitDurationsMs
    ) {
        return new AdjustedStandingsCalculator.Config(
                hasSetup,
                mandatoryStops,
                135,
                pitCostMode,
                pitCostOverrideSeconds,
                completedPitDurationsMs,
                referenceLapMode,
                manualReferenceLapMs,
                scope,
                ourTransponder,
                NOW);
    }

    private static FieldStateService.FieldParticipant team(
            String transponder,
            String category,
            int laps,
            int stopsMade
    ) {
        return new FieldStateService.FieldParticipant(
                transponder, "Team " + transponder, category, null,
                laps, stopsMade, false, null, List.of());
    }

    private static AdjustedStandingsCalculator.Row row(
            AdjustedStandingsCalculator.Result result,
            String transponder
    ) {
        return result.rows().stream()
                .filter(candidate -> candidate.transponder().equals(transponder))
                .findFirst()
                .orElseThrow();
    }
}
