package com.karttracker.service;

import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.PitStopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class FieldStateService {

    private static final Duration RECENT_LAP_WINDOW = Duration.ofMinutes(10);
    private static final int MAX_RECENT_LAPS = 50;

    private final LapRepository lapRepository;
    private final PitStopRepository pitStopRepository;
    private final Map<String, Map<String, ParticipantState>> sessions = new ConcurrentHashMap<>();

    @Transactional(readOnly = true)
    public synchronized void applyProviderUpdates(
            String sessionId,
            List<ParticipantUpdate> updates,
            boolean fullSnapshot,
            Instant observedAt
    ) {
        Map<String, ParticipantState> current = sessions.computeIfAbsent(sessionId, ignored -> new HashMap<>());
        Map<String, Integer> persistedStops = new HashMap<>();
        Map<String, PitStop> openStops = new HashMap<>();
        Map<String, Map<Integer, CleanLapSample>> recentLaps = new HashMap<>();

        if (fullSnapshot) {
            for (PitStop stop : pitStopRepository.findBySessionIdOrderByEntryTimeAsc(sessionId)) {
                persistedStops.merge(stop.getKartNumber(), 1, Integer::sum);
                if (stop.getExitTime() == null) openStops.put(stop.getKartNumber(), stop);
            }
            Instant from = observedAt.minus(RECENT_LAP_WINDOW);
            for (Lap lap : lapRepository.findRecentCleanLaps(sessionId, from, observedAt)) {
                recentLaps.computeIfAbsent(lap.getKartNumber(), ignored -> new LinkedHashMap<>())
                        .put(lap.getLapNumber(), sample(lap));
            }
        }

        Map<String, ParticipantState> next = fullSnapshot ? new HashMap<>() : current;
        for (ParticipantUpdate update : updates) {
            if (update.transponder() == null || update.transponder().isBlank()) continue;
            String transponder = update.transponder().trim();
            ParticipantState previous = current.get(transponder);
            ParticipantState state = previous == null
                    ? new ParticipantState(transponder)
                    : previous.copy();

            if (fullSnapshot) {
                state.team = clean(update.teamName());
                state.category = clean(update.category());
                state.categoryColor = clean(update.categoryColor());
            } else {
                if (hasText(update.teamName())) state.team = update.teamName().trim();
                if (hasText(update.category())) state.category = update.category().trim();
                if (hasText(update.categoryColor())) state.categoryColor = update.categoryColor().trim();
            }
            if (update.laps() != null && update.laps() >= 0) {
                state.laps = fullSnapshot ? update.laps() : Math.max(state.laps, update.laps());
            }
            if (update.stopsMade() != null && update.stopsMade() >= 0) {
                state.stopsMade = fullSnapshot ? update.stopsMade() : Math.max(state.stopsMade, update.stopsMade());
            }

            if (fullSnapshot) {
                state.stopsMade = Math.max(state.stopsMade, persistedStops.getOrDefault(transponder, 0));
                if (update.stopsMade() == null) {
                    state.stopsMade = persistedStops.getOrDefault(transponder, 0);
                }
                state.recentCleanLaps.clear();
                state.recentCleanLaps.putAll(recentLaps.getOrDefault(transponder, Map.of()));
            }

            if (update.inPit() != null) {
                state.inPit = update.inPit();
                if (state.inPit) {
                    PitStop openStop = openStops.get(transponder);
                    state.pitStartedAt = openStop != null
                            ? openStop.getEntryTime()
                            : previous != null && previous.inPit && previous.pitStartedAt != null
                                    ? previous.pitStartedAt
                                    : observedAt;
                } else {
                    state.pitStartedAt = null;
                }
            } else if (fullSnapshot && openStops.containsKey(transponder)) {
                state.inPit = true;
                state.pitStartedAt = openStops.get(transponder).getEntryTime();
            } else if (fullSnapshot) {
                state.inPit = false;
                state.pitStartedAt = null;
            }

            pruneRecentLaps(state, observedAt);
            next.put(transponder, state);
        }

        if (fullSnapshot) sessions.put(sessionId, next);
    }

    public synchronized void recordLap(String sessionId, Lap lap) {
        if (sessionId == null || lap == null || lap.getKartNumber() == null) return;
        Map<String, ParticipantState> field =
                sessions.computeIfAbsent(sessionId, ignored -> new HashMap<>());
        ParticipantState state = field.computeIfAbsent(
                lap.getKartNumber(), ParticipantState::new);
        if (lap.getLapNumber() != null && lap.getLapNumber() >= 0) {
            state.laps = Math.max(state.laps, lap.getLapNumber());
            if (lap.getCategoryColor() != null && !lap.getCategoryColor().isBlank()) {
                state.categoryColor = lap.getCategoryColor();
            }
            if (lap.isPitLap()) state.recentCleanLaps.remove(lap.getLapNumber());
            else if (lap.getTimestamp() != null && lap.getLapTimeMs() != null && lap.getLapTimeMs() > 0) {
                state.recentCleanLaps.put(lap.getLapNumber(), sample(lap));
            }
        }
        pruneRecentLaps(state, Instant.now());
    }

    public synchronized void updatePitState(
            String sessionId,
            String transponder,
            String teamName,
            boolean inPit,
            Instant changedAt
    ) {
        if (sessionId == null || transponder == null || transponder.isBlank()) return;
        Map<String, ParticipantState> field =
                sessions.computeIfAbsent(sessionId, ignored -> new HashMap<>());
        ParticipantState state = field.computeIfAbsent(transponder, ParticipantState::new);
        if (hasText(teamName)) state.team = teamName.trim();
        if (inPit && !state.inPit) state.stopsMade += 1;
        state.inPit = inPit;
        state.pitStartedAt = inPit ? changedAt : null;
    }

    public synchronized List<FieldParticipant> getField(String sessionId) {
        return sessions.getOrDefault(sessionId, Map.of()).values().stream()
                .map(ParticipantState::toRecord)
                .sorted(Comparator.comparing(FieldParticipant::transponder))
                .toList();
    }

    public synchronized void removeSession(String sessionId) {
        sessions.remove(sessionId);
    }

    private static CleanLapSample sample(Lap lap) {
        return new CleanLapSample(lap.getLapNumber(), lap.getTimestamp(), lap.getLapTimeMs());
    }

    private static void pruneRecentLaps(ParticipantState state, Instant observedAt) {
        Instant cutoff = observedAt.minus(RECENT_LAP_WINDOW);
        state.recentCleanLaps.values().removeIf(sample ->
                sample.timestamp() == null || sample.timestamp().isBefore(cutoff)
                        || sample.timestamp().isAfter(observedAt));
        List<CleanLapSample> samples = new ArrayList<>(state.recentCleanLaps.values());
        samples.sort(Comparator.comparing(CleanLapSample::timestamp));
        for (int index = 0; samples.size() - index > MAX_RECENT_LAPS; index++) {
            state.recentCleanLaps.remove(samples.get(index).lapNumber());
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String clean(String value) {
        return hasText(value) ? value.trim() : null;
    }

    public record ParticipantUpdate(
            String transponder,
            String teamName,
            String category,
            String categoryColor,
            Integer laps,
            Integer stopsMade,
            Boolean inPit
    ) { }

    public record CleanLapSample(int lapNumber, Instant timestamp, long lapTimeMs) { }

    public record FieldParticipant(
            String transponder,
            String teamName,
            String category,
            String categoryColor,
            int laps,
            int stopsMade,
            boolean inPit,
            Instant pitStartedAt,
            List<CleanLapSample> recentCleanLaps
    ) { }

    private static final class ParticipantState {
        private final String transponder;
        private String team;
        private String category;
        private String categoryColor;
        private int laps;
        private int stopsMade;
        private boolean inPit;
        private Instant pitStartedAt;
        private final Map<Integer, CleanLapSample> recentCleanLaps = new LinkedHashMap<>();

        private ParticipantState(String transponder) {
            this.transponder = transponder;
        }

        private ParticipantState copy() {
            ParticipantState copy = new ParticipantState(transponder);
            copy.team = team;
            copy.category = category;
            copy.categoryColor = categoryColor;
            copy.laps = laps;
            copy.stopsMade = stopsMade;
            copy.inPit = inPit;
            copy.pitStartedAt = pitStartedAt;
            copy.recentCleanLaps.putAll(recentCleanLaps);
            return copy;
        }

        private FieldParticipant toRecord() {
            return new FieldParticipant(
                    transponder,
                    team,
                    category,
                    categoryColor,
                    laps,
                    stopsMade,
                    inPit,
                    pitStartedAt,
                    List.copyOf(recentCleanLaps.values()));
        }
    }
}
