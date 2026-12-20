package com.karttracker.service;

import com.karttracker.dto.LapComparisonDto;
import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.RaceSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LapComparisonService {

    private static final Set<Integer> ALLOWED_TOP_COUNTS = Set.of(3, 5, 10);

    private final LapRepository lapRepository;
    private final RaceSessionRepository sessionRepository;
    private final ApexTimingClient apexTimingClient;

    public LapComparisonDto compare(String sessionId, int topCount) {
        if (!ALLOWED_TOP_COUNTS.contains(topCount)) {
            throw new IllegalArgumentException("Top count must be 3, 5, or 10");
        }

        RaceSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session was not found"));
        if (session.getTimingSource() == Lap.TimingSource.MANUAL) {
            return unavailable(topCount);
        }

        Map<String, Lap> latestLapByKart = lapRepository.findBySessionIdOrderByLapNumberAsc(sessionId)
                .stream()
                .filter(lap -> !lap.isPitLap())
                .collect(Collectors.toMap(
                        Lap::getKartNumber,
                        Function.identity(),
                        (first, next) -> next.getLapNumber() > first.getLapNumber()
                                || (next.getLapNumber().equals(first.getLapNumber())
                                && next.getTimestamp().isAfter(first.getTimestamp()))
                                ? next : first
                ));

        Lap ownLastLap = latestLapByKart.get(session.getKartNumber());
        if (ownLastLap == null || ownLastLap.getCategoryColor() == null) {
            return new LapComparisonDto(true, null, null, false, topCount, 0,
                    ownLastLap == null ? null : ownLastLap.getLapTimeMs(),
                    null, null, List.of());
        }

        List<String> observedColorClasses = latestLapByKart.values().stream()
                .map(Lap::getCategoryColor)
                .filter(color -> color != null && !color.isBlank())
                .toList();
        String categoryLabel = ApexCategoryClassifier
                .categoryFor(ownLastLap.getCategoryColor(), observedColorClasses)
                .orElse(null);
        List<Lap> categoryCompetitors = latestLapByKart.values().stream()
                .filter(lap -> !lap.getKartNumber().equals(session.getKartNumber()))
                .filter(lap -> sameCategory(
                        ownLastLap.getCategoryColor(), categoryLabel, lap.getCategoryColor(),
                        observedColorClasses))
                .sorted(Comparator.comparingLong(Lap::getLapTimeMs))
                .toList();
        boolean ownFastestInCategory = !categoryCompetitors.isEmpty()
                && categoryCompetitors.stream()
                .noneMatch(lap -> lap.getLapTimeMs() < ownLastLap.getLapTimeMs());
        List<Lap> topCompetitors = categoryCompetitors.stream()
                .limit(topCount)
                .toList();
        if (topCompetitors.isEmpty()) {
            return new LapComparisonDto(
                    true, ownLastLap.getCategoryColor(), categoryLabel, ownFastestInCategory, topCount, 0,
                    ownLastLap.getLapTimeMs(), null, null, List.of());
        }

        long averageLapMs = Math.round(topCompetitors.stream()
                .mapToLong(Lap::getLapTimeMs)
                .average()
                .orElseThrow());
        List<LapComparisonDto.CompetitorLap> competitors = topCompetitors.stream()
                .map(lap -> new LapComparisonDto.CompetitorLap(
                        lap.getKartNumber(),
                        session.getTimingSource() == Lap.TimingSource.APEX_TIMING
                                ? apexTimingClient.teamNameForKart(lap.getKartNumber()).orElse(null)
                                : null,
                        lap.getLapTimeMs()))
                .toList();
        return new LapComparisonDto(
                true,
                ownLastLap.getCategoryColor(),
                categoryLabel,
                ownFastestInCategory,
                topCount,
                topCompetitors.size(),
                ownLastLap.getLapTimeMs(),
                averageLapMs,
                ownLastLap.getLapTimeMs() - averageLapMs,
                competitors
        );
    }

    private LapComparisonDto unavailable(int topCount) {
        return new LapComparisonDto(false, null, null, false, topCount, 0, null, null, null, List.of());
    }

    private boolean sameCategory(
            String ownColorClass,
            String ownCategoryLabel,
            String competitorColorClass,
            List<String> observedColorClasses
    ) {
        if (ownCategoryLabel != null) {
            return ApexCategoryClassifier.categoryFor(competitorColorClass, observedColorClasses)
                    .filter(ownCategoryLabel::equals)
                    .isPresent();
        }
        return ownColorClass.equalsIgnoreCase(competitorColorClass);
    }
}
