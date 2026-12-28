package com.karttracker.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class AdjustedStandingsCalculator {

    private static final int MIN_REFERENCE_LAP_SAMPLES = 20;
    private static final int MIN_MEASURED_PIT_STOPS = 5;
    private static final Duration REFERENCE_WINDOW = Duration.ofMinutes(10);

    private AdjustedStandingsCalculator() { }

    /**
     * Stops owed convert box time back into lap equivalents; an active box visit counts as a stop made,
     * with only its unspent minimum time added. Unknown categories use the field's maximum stop count.
     * Reference laps use the median clean lap in the last ten minutes and require twenty samples;
     * measured pit cost uses the median of five completed stops and never falls below the track minimum.
     */
    public static Result computeAdjustedStandings(List<FieldStateService.FieldParticipant> field, Config config) {
        List<FieldStateService.FieldParticipant> participants = field == null ? List.of() : List.copyOf(field);
        Instant observedAt = config.observedAt() == null ? Instant.now() : config.observedAt();
        Map<String, Integer> mandatoryStops = config.mandatoryStopsByCategory() == null
                ? Map.of()
                : config.mandatoryStopsByCategory().entrySet().stream()
                        .collect(java.util.stream.Collectors.toUnmodifiableMap(
                                entry -> normalize(entry.getKey()),
                                entry -> Math.max(0, entry.getValue())));
        String ourCategory = participants.stream()
                .filter(team -> Objects.equals(team.transponder(), config.ourTransponder()))
                .map(FieldStateService.FieldParticipant::category)
                .map(AdjustedStandingsCalculator::normalize)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        boolean categoryUnavailable = "category".equals(config.scope())
                && ourCategory == null;
        List<FieldStateService.FieldParticipant> scopedField = participants.stream()
                .filter(team -> !"category".equals(config.scope())
                        || (ourCategory != null && Objects.equals(normalize(team.category()), ourCategory)))
                .toList();
        int maxStopsInField = scopedField.stream()
                .mapToInt(FieldStateService.FieldParticipant::stopsMade)
                .max()
                .orElse(0);

        PitCost pitCost = resolvePitCost(config);
        ReferenceLap referenceLap = resolveReferenceLap(participants, ourCategory, config, observedAt);
        Comparator<FieldStateService.FieldParticipant> rawOrder =
                Comparator.comparingInt(FieldStateService.FieldParticipant::laps).reversed()
                        .thenComparing(FieldStateService.FieldParticipant::transponder);
        List<FieldStateService.FieldParticipant> rawSorted = scopedField.stream()
                .sorted(rawOrder)
                .toList();
        Map<String, Integer> rawPositions = new java.util.HashMap<>();
        for (int index = 0; index < rawSorted.size(); index++) {
            rawPositions.put(rawSorted.get(index).transponder(), index + 1);
        }

        List<CalculatedRow> calculated = new ArrayList<>();
        for (FieldStateService.FieldParticipant team : scopedField) {
            String category = normalize(team.category());
            boolean categoryUnknown = category == null
                    || (config.hasRaceSetup() && !mandatoryStops.containsKey(category));
            int stopsRequired = !categoryUnknown && mandatoryStops.containsKey(category)
                    ? mandatoryStops.get(category)
                    : maxStopsInField;
            int stopsMade = Math.max(0, team.stopsMade());
            int stopsOwed = Math.max(0, stopsRequired - stopsMade);
            double remainingActivePitSeconds = 0;
            if (team.inPit()) {
                double elapsed = team.pitStartedAt() == null
                        ? 0
                        : Math.max(0, Duration.between(team.pitStartedAt(), observedAt).toMillis() / 1000.0);
                remainingActivePitSeconds = Math.max(0, pitCost.seconds() - elapsed);
            }
            double timeOwedSeconds = stopsOwed * pitCost.seconds() + remainingActivePitSeconds;
            double adjustedLaps = referenceLap.lapMs() == null
                    ? team.laps()
                    : team.laps() - timeOwedSeconds / (referenceLap.lapMs() / 1000.0);
            calculated.add(new CalculatedRow(
                    team,
                    stopsRequired,
                    stopsMade,
                    stopsOwed,
                    timeOwedSeconds,
                    adjustedLaps,
                    rawPositions.get(team.transponder()),
                    categoryUnknown));
        }

        calculated.sort(Comparator
                .comparingDouble((CalculatedRow row) -> row.adjustedLaps()).reversed()
                .thenComparingInt(row -> row.rawPosition()));
        if (referenceLap.lapMs() == null) {
            calculated.sort(Comparator.comparingInt(CalculatedRow::rawPosition));
        }

        double leaderAdjustedLaps = calculated.isEmpty() ? 0 : calculated.get(0).adjustedLaps();
        Double ourAdjustedLaps = calculated.stream()
                .filter(row -> Objects.equals(row.participant().transponder(), config.ourTransponder()))
                .map(CalculatedRow::adjustedLaps)
                .findFirst()
                .orElse(null);
        double referenceLapSeconds = referenceLap.lapMs() == null
                ? 0
                : referenceLap.lapMs() / 1000.0;
        List<Row> rows = new ArrayList<>();
        for (int index = 0; index < calculated.size(); index++) {
            CalculatedRow result = calculated.get(index);
            int adjustedPosition = index + 1;
            Double gapToLeader = referenceLap.lapMs() == null
                    ? null
                    : roundedSeconds((leaderAdjustedLaps - result.adjustedLaps()) * referenceLapSeconds);
            Double gapToOurTeam = referenceLap.lapMs() == null || ourAdjustedLaps == null
                    ? null
                    : roundedSeconds((ourAdjustedLaps - result.adjustedLaps()) * referenceLapSeconds);
            rows.add(new Row(
                    adjustedPosition,
                    result.rawPosition(),
                    result.rawPosition() - adjustedPosition,
                    result.participant().transponder(),
                    result.participant().teamName(),
                    result.participant().category(),
                    result.participant().laps(),
                    result.stopsMade(),
                    result.stopsRequired(),
                    result.stopsOwed(),
                    roundedSeconds(result.timeOwedSeconds()),
                    roundToTwoDecimals(result.adjustedLaps()),
                    gapToLeader,
                    gapToOurTeam,
                    result.categoryUnknown(),
                    result.participant().inPit()));
        }

        return new Result(
                config.scope(),
                ourCategory,
                categoryUnavailable,
                referenceLap.lapMs(),
                referenceLap.source(),
                referenceLap.sampleCount(),
                pitCost.seconds(),
                pitCost.source(),
                pitCost.measuredSamples(),
                observedAt,
                config.pitCostMode(),
                config.pitCostOverrideSeconds(),
                config.referenceLapMode(),
                config.manualReferenceLapMs(),
                List.copyOf(rows));
    }

    private static PitCost resolvePitCost(Config config) {
        double minimum = Math.max(1, config.trackMinimumPitCostSeconds());
        if ("override".equals(config.pitCostMode())
                && config.pitCostOverrideSeconds() != null
                && config.pitCostOverrideSeconds() > 0) {
            return new PitCost(config.pitCostOverrideSeconds(), "OVERRIDE", validPitDurations(config).size());
        }

        List<Long> durations = validPitDurations(config);
        if ("measured".equals(config.pitCostMode()) && durations.size() >= MIN_MEASURED_PIT_STOPS) {
            double median = median(durations) / 1000.0;
            if (median >= minimum) return new PitCost(median, "MEASURED", durations.size());
            return new PitCost(minimum, "MEASURED_TRACK_MINIMUM", durations.size());
        }
        String source = "measured".equals(config.pitCostMode())
                ? "MEASURED_FALLBACK_TRACK_MINIMUM"
                : "TRACK_MINIMUM";
        return new PitCost(minimum, source, durations.size());
    }

    private static List<Long> validPitDurations(Config config) {
        if (config.completedPitDurationsMs() == null) return List.of();
        return config.completedPitDurationsMs().stream()
                .filter(duration -> duration != null && duration > 0)
                .sorted()
                .toList();
    }

    private static ReferenceLap resolveReferenceLap(
            List<FieldStateService.FieldParticipant> field,
            String ourCategory,
            Config config,
            Instant observedAt
    ) {
        if ("manual".equals(config.referenceLapMode())) {
            Long manual = config.manualReferenceLapMs();
            return new ReferenceLap(manual != null && manual > 0 ? manual : null, "MANUAL", 0);
        }

        boolean categoryMode = "category".equals(config.referenceLapMode());
        List<Long> samples = field.stream()
                .filter(team -> !categoryMode || (ourCategory != null
                        && Objects.equals(normalize(team.category()), ourCategory)))
                .flatMap(team -> team.recentCleanLaps().stream())
                .filter(sample -> sample.timestamp() != null
                        && !sample.timestamp().isBefore(observedAt.minus(REFERENCE_WINDOW))
                        && !sample.timestamp().isAfter(observedAt)
                        && sample.lapTimeMs() > 0)
                .map(FieldStateService.CleanLapSample::lapTimeMs)
                .sorted()
                .toList();
        if (samples.size() < MIN_REFERENCE_LAP_SAMPLES) {
            return new ReferenceLap(null, "INSUFFICIENT_SAMPLES", samples.size());
        }
        String source = categoryMode ? "CATEGORY_MEDIAN" : "FIELD_MEDIAN";
        return new ReferenceLap(Math.round(median(samples)), source, samples.size());
    }

    private static double median(List<? extends Number> values) {
        int middle = values.size() / 2;
        double upper = values.get(middle).doubleValue();
        return values.size() % 2 == 1
                ? upper
                : (values.get(middle - 1).doubleValue() + upper) / 2;
    }

    private static String normalize(String category) {
        if (category == null || category.isBlank()) return null;
        return category.trim().toUpperCase(Locale.ROOT);
    }

    private static double roundedSeconds(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static double roundToTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public record Config(
            boolean hasRaceSetup,
            Map<String, Integer> mandatoryStopsByCategory,
            double trackMinimumPitCostSeconds,
            String pitCostMode,
            Integer pitCostOverrideSeconds,
            List<Long> completedPitDurationsMs,
            String referenceLapMode,
            Long manualReferenceLapMs,
            String scope,
            String ourTransponder,
            Instant observedAt
    ) { }

    public record Row(
            int adjustedPosition,
            int rawPosition,
            int positionChange,
            String transponder,
            String team,
            String category,
            int laps,
            int stopsMade,
            int stopsRequired,
            int stopsOwed,
            double timeOwedSeconds,
            double adjustedLaps,
            Double adjustedGapToLeaderSeconds,
            Double adjustedGapToOurTeamSeconds,
            boolean categoryUnknown,
            boolean inPit
    ) { }

    public record Result(
            String scope,
            String ourCategory,
            boolean categoryUnavailable,
            Long referenceLapMs,
            String referenceLapSource,
            int referenceLapSamples,
            double pitCostSeconds,
            String pitCostSource,
            int measuredPitStopSamples,
            Instant observedAt,
            String pitCostMode,
            Integer pitCostOverrideSeconds,
            String referenceLapMode,
            Long manualReferenceLapMs,
            List<Row> rows
    ) { }

    private record PitCost(double seconds, String source, int measuredSamples) { }

    private record ReferenceLap(Long lapMs, String source, int sampleCount) { }

    private record CalculatedRow(
            FieldStateService.FieldParticipant participant,
            int stopsRequired,
            int stopsMade,
            int stopsOwed,
            double timeOwedSeconds,
            double adjustedLaps,
            int rawPosition,
            boolean categoryUnknown
    ) { }
}
