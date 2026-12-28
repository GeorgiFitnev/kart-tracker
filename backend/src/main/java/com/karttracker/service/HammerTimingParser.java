package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HammerTimingParser {

    public record ParsedLap(String kartNumber, int lapNumber, long lapTimeMs, String category) {}

    public record PitEvent(String kartNumber, boolean entering) {}

    public record Result(
            List<ParsedLap> laps,
            List<PitEvent> pitEvents,
            List<FieldStateService.ParticipantUpdate> fieldParticipants,
            boolean fullFieldSnapshot
    ) {}

    private final Map<String, ParticipantState> participants = new HashMap<>();

    public synchronized void reset() {
        participants.clear();
    }

    public synchronized Result parse(JsonNode message) {
        List<ParsedLap> laps = new ArrayList<>();
        List<PitEvent> pitEvents = new ArrayList<>();
        List<FieldStateService.ParticipantUpdate> fieldParticipants = new ArrayList<>();
        String type = message.path("type").asText();
        JsonNode data = message.path("data");
        boolean fullFieldSnapshot = false;

        switch (type) {
            case "session_snapshot" -> {
                JsonNode standings = data.path("standings");
                if (standings.isArray()) {
                    standings.forEach(row -> updateStanding(row, laps, pitEvents, fieldParticipants));
                    fullFieldSnapshot = true;
                }
            }
            case "standings_delta" -> {
                JsonNode changes = data.path("changes");
                if (changes.isArray()) {
                    changes.forEach(row -> updateStanding(row, laps, pitEvents, fieldParticipants));
                }
            }
            case "lap_recorded" -> addRecordedLap(data, laps, fieldParticipants);
            default -> { }
        }

        return new Result(
                List.copyOf(laps),
                List.copyOf(pitEvents),
                List.copyOf(fieldParticipants),
                fullFieldSnapshot);
    }

    private void updateStanding(
            JsonNode row,
            List<ParsedLap> laps,
            List<PitEvent> pitEvents,
            List<FieldStateService.ParticipantUpdate> fieldParticipants
    ) {
        String participantId = text(row, "participant_id");
        if (participantId.isBlank()) return;

        ParticipantState state = participants.computeIfAbsent(participantId, ignored -> new ParticipantState());
        updateIdentity(state, row);

        int currentLap = row.path("laps").asInt(-1);
        Long lapTimeMs = parseLapTimeMs(row.get("last_lap"));
        if (currentLap > 0 && currentLap > state.laps
                && lapTimeMs != null && !state.kartNumber.isBlank()) {
            laps.add(new ParsedLap(state.kartNumber, currentLap, lapTimeMs, state.category));
        }
        if (currentLap >= 0) state.laps = Math.max(state.laps, currentLap);

        JsonNode inPits = row.get("in_pits");
        if (inPitsIsBoolean(inPits)) {
            boolean currentPitState = inPits.asBoolean();
            if (state.inPits == null) {
                if (currentPitState && !state.kartNumber.isBlank()) {
                    pitEvents.add(new PitEvent(state.kartNumber, true));
                }
            } else if (state.inPits != currentPitState && !state.kartNumber.isBlank()) {
                pitEvents.add(new PitEvent(state.kartNumber, currentPitState));
            }
            state.inPits = currentPitState;
        }
        fieldParticipants.add(state.toUpdate());
    }

    private void addRecordedLap(
            JsonNode data,
            List<ParsedLap> laps,
            List<FieldStateService.ParticipantUpdate> fieldParticipants
    ) {
        String participantId = text(data, "participant_id");
        if (participantId.isBlank()) return;
        ParticipantState state = participants.computeIfAbsent(participantId, ignored -> new ParticipantState());
        updateIdentity(state, data);
        if (state.kartNumber.isBlank()) return;

        int lapNumber = data.path("lap_number").asInt(state.laps + 1);
        if (lapNumber <= state.laps) return;

        Long lapTimeMs = parseLapTimeMs(data.get("lap_time"));
        if (lapTimeMs == null) return;

        laps.add(new ParsedLap(state.kartNumber, lapNumber, lapTimeMs, state.category));
        state.laps = lapNumber;
        fieldParticipants.add(state.toUpdate());
    }

    private static void updateIdentity(ParticipantState state, JsonNode row) {
        String kartNumber = text(row, "kart_number");
        if (!kartNumber.isBlank()) state.kartNumber = kartNumber;

        String category = text(row, "category");
        if (!category.isBlank()) state.category = category;
        String teamName = text(row, "team_name");
        if (teamName.isBlank()) teamName = text(row, "team");
        if (teamName.isBlank()) teamName = text(row, "teamName");
        if (teamName.isBlank()) teamName = text(row, "name");
        if (!teamName.isBlank()) state.teamName = teamName;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText().trim();
    }

    private static boolean inPitsIsBoolean(JsonNode node) {
        return node != null && node.isBoolean();
    }

    static Long parseLapTimeMs(JsonNode value) {
        if (value == null || value.isNull()) return null;

        if (value.isNumber()) {
            double number = value.asDouble();
            if (!Double.isFinite(number) || number <= 0) return null;
            return Math.round(number > 1000 ? number : number * 1000);
        }

        String text = value.asText().trim();
        if (text.isEmpty() || "OUT".equalsIgnoreCase(text)) return null;
        String[] parts = text.split(":", -1);
        if (parts.length > 3) return null;

        try {
            BigDecimal seconds = BigDecimal.ZERO;
            for (String part : parts) {
                seconds = seconds.multiply(BigDecimal.valueOf(60))
                        .add(new BigDecimal(part));
            }
            if (seconds.signum() <= 0) return null;
            return seconds.multiply(BigDecimal.valueOf(1000))
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }

    private static final class ParticipantState {
        private String kartNumber = "";
        private String teamName;
        private String category;
        private int laps;
        private Boolean inPits;

        private FieldStateService.ParticipantUpdate toUpdate() {
            return new FieldStateService.ParticipantUpdate(
                    kartNumber,
                    teamName,
                    category,
                    null,
                    laps,
                    null,
                    inPits);
        }
    }
}
