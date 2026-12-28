package com.karttracker.service;

import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser for the Apex Timing live socket (wss://live-data.apex-timing.com:PORT/, one port per track).
 *
 * Protocol (reverse-engineered from captured frames):
 *
 *  - A message is one or more lines separated by \n; every line is "key|param|value".
 *  - On connect the server sends  init|r|  followed by  grid||<tbody>…</tbody>  (the full results table as HTML).
 *    The header row (r0) tells which column holds what via data-type:
 *        sta = status icon, no = kart number, llp = last lap, blp = best lap,
 *        tlp = total laps, otr = time on track, pit = pit stop count
 *    Every other cell has data-id="r{rowId}c{col}" and a CSS class. Row ids are internal, the kart number is a cell.
 *  - Afterwards the server streams single-cell updates:   r{rowId}c{col}|{cssClass}|{value}
 *  - When a kart completes a lap it sends   r{rowId}|*|{lapTimeMs}|   (lap time as integer milliseconds).
 *    The lap counter cell (tlp) is usually updated in the same message, before the "*" line.
 *
 * Laps: emitted on each "*" line. The lap number comes from the tlp cell when present and current;
 * otherwise it is the previous lap number + 1.
 *
 * Pit: a kart is "in the pit" while its status cell has the CSS class {@code pitInClass} (default "si") or its
 * time-on-track cell has the class {@code pitTimeClass} (default "to"). Both defaults were inferred from one capture
 * (the only two karts with a pit stop count and no running on-track timer carried exactly these classes), so they
 * are configurable. A change of that state is reported as a {@link PitEvent}. When a grid is loaded, the current
 * state of every kart is reported once, which lets the receiver close or open a stop after a reconnect.
 */
public class ApexFrameParser {

    public record ParsedLap(String kartNumber, int lapNumber, long lapTimeMs, String categoryColor) {}

    public record KartInfo(String rowId, String categoryColor) {}

    public record TimingComment(String time, String flag, String kartNumber, String text) {}

    /** entering = true: the kart came into the pit; false: it is back on track. */
    public record PitEvent(String kartNumber, boolean entering) {}

    public record PitStopCount(String kartNumber, int count) {}

    public record Result(
            List<ParsedLap> laps,
            List<PitEvent> pitEvents,
            List<PitStopCount> pitStopCounts,
            List<TimingComment> comments,
            List<FieldStateService.ParticipantUpdate> fieldParticipants,
            boolean fullFieldSnapshot) {}

    private static final int DEFAULT_KART_COL = 3;
    private static final int DEFAULT_LAPS_COL = -1;
    private static final int DEFAULT_STATUS_COL = 2;
    private static final int DEFAULT_TRACK_COL = 10;
    private static final int DEFAULT_TEAM_COL = -1;
    private static final int DEFAULT_PIT_COUNT_COL = -1;

    private static final Pattern HEADER_CELL = Pattern.compile("data-id=\"c(\\d+)\"\\s+data-type=\"([^\"]*)\"");
    private static final Pattern GRID_CELL   = Pattern.compile("data-id=\"r(\\d+)c(\\d+)\"(?:\\s+class=\"([^\"]*)\")?[^>]*>([^<]*)<");
    private static final Pattern CELL_UPDATE = Pattern.compile("^r(\\d+)c(\\d+)\\|([^|]*)\\|(.*)$");
    private static final Pattern LAP_EVENT   = Pattern.compile("^r(\\d+)\\|\\*\\|(\\d+)(?:\\|.*)?$");
    private static final Pattern COMMENT_ENTRY = Pattern.compile(
            "<p\\b[^>]*>(.*?)</p>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern COMMENT_TIME = Pattern.compile(
            "<b\\b[^>]*>([^<]*)</b>", Pattern.CASE_INSENSITIVE);
    private static final Pattern COMMENT_FLAG = Pattern.compile(
            "data-flag\\s*=\\s*['\"]([^'\"]+)['\"]", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER_ELEMENT = Pattern.compile(
            "<(?:span|b|strong)\\b[^>]*>\\s*(\\d+)\\s*</(?:span|b|strong)>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LABELED_KART = Pattern.compile(
            "(?i)(?:kart|team|equipo|equipa|n[º°o.]|#)\\s*[:#]?\\s*(\\d+)\\b");
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");

    private final String pitInClass;
    private final String pitTimeClass;

    private int kartCol = DEFAULT_KART_COL;
    private int lapsCol = DEFAULT_LAPS_COL;
    private int statusCol = DEFAULT_STATUS_COL;
    private int trackCol = DEFAULT_TRACK_COL;
    private int teamCol = DEFAULT_TEAM_COL;
    private int pitCountCol = DEFAULT_PIT_COUNT_COL;

    /** rowId -> (column -> value) */
    private final Map<String, Map<Integer, String>> cells = new HashMap<>();
    /** rowId -> (column -> css class) */
    private final Map<String, Map<Integer, String>> classes = new HashMap<>();
    /** rowId -> last lap number we have seen/emitted */
    private final Map<String, Integer> lastLap = new HashMap<>();
    /** Last lap number emitted by a lap event (as distinct from a newer grid counter). */
    private final Map<String, Integer> lastLapEvent = new HashMap<>();
    /** Grid counter observed when the latest distinct-time lap event arrived. */
    private final Map<String, Integer> lastLapEventCounter = new HashMap<>();
    /** rowId -> last lap time, used to ignore a repeated Apex lap event */
    private final Map<String, Long> lastLapTime = new HashMap<>();
    private boolean historicalReplay;
    /** rowId -> was the kart in the pit at the last check */
    private final Map<String, Boolean> inPit = new HashMap<>();
    /** rowId -> last cumulative pit-stop count reported */
    private final Map<String, Integer> pitStopCounts = new HashMap<>();

    public ApexFrameParser() {
        this("si", "to");
    }

    /** An empty class name disables that signal. */
    public ApexFrameParser(String pitInClass, String pitTimeClass) {
        this.pitInClass = pitInClass == null ? "" : pitInClass.trim();
        this.pitTimeClass = pitTimeClass == null ? "" : pitTimeClass.trim();
    }

    /** Forget everything (call on every new connection). */
    public synchronized void reset() {
        cells.clear();
        classes.clear();
        lastLap.clear();
        lastLapEvent.clear();
        lastLapEventCounter.clear();
        lastLapTime.clear();
        inPit.clear();
        pitStopCounts.clear();
        historicalReplay = false;
        kartCol = DEFAULT_KART_COL;
        lapsCol = DEFAULT_LAPS_COL;
        statusCol = DEFAULT_STATUS_COL;
        trackCol = DEFAULT_TRACK_COL;
        teamCol = DEFAULT_TEAM_COL;
        pitCountCol = DEFAULT_PIT_COUNT_COL;
    }

    /** Laps only (kept for callers that do not care about the pit). */
    public synchronized List<ParsedLap> parse(String message) {
        return parseFrame(message).laps();
    }

    /** Process one WebSocket text message. */
    public synchronized Result parseFrame(String message) {
        List<ParsedLap> laps = new ArrayList<>();
        List<PitEvent> pit = new ArrayList<>();
        List<PitStopCount> pitCounts = new ArrayList<>();
        List<TimingComment> comments = new ArrayList<>();
        List<FieldStateService.ParticipantUpdate> fieldParticipants = new ArrayList<>();
        boolean fullFieldSnapshot = false;
        if (message == null || message.isEmpty()) {
            return new Result(laps, pit, pitCounts, comments, fieldParticipants, false);
        }

        for (String line : message.split("\\r?\\n")) {
            if (line.isEmpty()) continue;

            if (line.startsWith("init|")) {
                cells.clear();
                classes.clear();
                inPit.clear();
                pitStopCounts.clear();
                continue;
            }
            if (line.startsWith("grid|")) {
                loadGrid(line, pit, pitCounts, fieldParticipants);
                fullFieldSnapshot = true;
                continue;
            }
            if (line.startsWith("com|")) {
                String[] parts = line.split("\\|", 3);
                if (parts.length > 2) comments.addAll(parseComments(parts[2]));
                continue;
            }
            if (line.charAt(0) != 'r') continue;

            Matcher m = CELL_UPDATE.matcher(line);
            if (m.matches()) {
                String row = m.group(1);
                int col = Integer.parseInt(m.group(2));
                cells.computeIfAbsent(row, k -> new HashMap<>()).put(col, m.group(4).trim());
                classes.computeIfAbsent(row, k -> new HashMap<>()).put(col, m.group(3));
                if (col == statusCol || col == trackCol) checkPit(row, pit);
                if (col == pitCountCol) checkPitStopCount(row, pitCounts);
                addFieldParticipant(row, fieldParticipants);
                continue;
            }

            m = LAP_EVENT.matcher(line);
            if (m.matches()) {
                String row = m.group(1);
                ParsedLap lap = lapEvent(row, Long.parseLong(m.group(2)));
                if (lap != null) laps.add(lap);
                addFieldParticipant(row, fieldParticipants);
            }
        }
        return new Result(laps, pit, pitCounts, comments, fieldParticipants, fullFieldSnapshot);
    }

    public synchronized void beginHistoricalReplay() {
        lastLap.clear();
        lastLapEvent.clear();
        lastLapEventCounter.clear();
        lastLapTime.clear();
        historicalReplay = true;
    }

    public synchronized void endHistoricalReplay() {
        historicalReplay = false;
    }

    public synchronized Optional<String> teamNameForKart(String kartNumber) {
        if (kartNumber == null || kartNumber.isBlank() || teamCol < 0) return Optional.empty();
        for (String row : cells.keySet()) {
            if (!kartNumber.trim().equals(cell(row, kartCol))) continue;
            String teamName = cell(row, teamCol);
            if (teamName != null && !teamName.isBlank()) return Optional.of(teamName.trim());
        }
        return Optional.empty();
    }

    public synchronized Optional<KartInfo> kartInfoFor(String kartNumber) {
        if (kartNumber == null || kartNumber.isBlank()) return Optional.empty();
        for (String row : cells.keySet()) {
            if (!kartNumber.trim().equals(cell(row, kartCol))) continue;
            String categoryColor = cssClass(row, kartCol);
            return Optional.of(new KartInfo(
                    row, categoryColor == null || categoryColor.isBlank() ? null : categoryColor));
        }
        return Optional.empty();
    }

    public synchronized void seedLapProgressForKart(String kartNumber, int lapNumber, long lapTimeMs) {
        if (kartNumber == null || kartNumber.isBlank() || lapNumber < 1 || lapTimeMs < 1) return;
        for (String row : cells.keySet()) {
            if (!kartNumber.trim().equals(cell(row, kartCol))) continue;
            int currentLap = lastLap.getOrDefault(row, 0);
            if (currentLap <= lapNumber) {
                lastLap.put(row, lapNumber);
                lastLapTime.put(row, lapTimeMs);
                lastLapEvent.put(row, lapNumber);
                lastLapEventCounter.put(row, lapNumber);
            }
            return;
        }
    }

    // ── internals ────────────────────────────────────────────────────────────

    private void loadGrid(
            String line,
            List<PitEvent> pit,
            List<PitStopCount> pitCounts,
            List<FieldStateService.ParticipantUpdate> fieldParticipants
    ) {
        String[] parts = line.split("\\|", 3);   // grid | (empty) | <html>
        String html = parts.length > 2 ? parts[2] : "";

        kartCol = DEFAULT_KART_COL;
        lapsCol = DEFAULT_LAPS_COL;
        statusCol = DEFAULT_STATUS_COL;
        trackCol = DEFAULT_TRACK_COL;
        teamCol = DEFAULT_TEAM_COL;
        pitCountCol = DEFAULT_PIT_COUNT_COL;
        Matcher h = HEADER_CELL.matcher(html);
        while (h.find()) {
            int col = Integer.parseInt(h.group(1));
            switch (h.group(2)) {
                case "no"  -> kartCol = col;
                case "tlp" -> lapsCol = col;
                case "sta" -> statusCol = col;
                case "otr" -> trackCol = col;
                case "dr" -> teamCol = col;
                case "pit" -> pitCountCol = col;
                default -> { }
            }
        }

        cells.clear();
        classes.clear();
        pitStopCounts.clear();
        Matcher c = GRID_CELL.matcher(html);
        while (c.find()) {
            int col = Integer.parseInt(c.group(2));
            cells.computeIfAbsent(c.group(1), k -> new HashMap<>()).put(col, c.group(4).trim());
            classes.computeIfAbsent(c.group(1), k -> new HashMap<>()).put(col, c.group(3) == null ? "" : c.group(3));
        }

        // Seed live counters; historical replay counts each lap event from race start instead.
        if (!historicalReplay && lapsCol >= 0) {
            for (String row : cells.keySet()) {
                lastLap.merge(row, toInt(cell(row, lapsCol)), Math::max);
            }
        }

        // Report the pit state of every kart once
        inPit.clear();
        for (String row : cells.keySet()) {
            checkPitStopCount(row, pitCounts);
            boolean now = computeInPit(row);
            inPit.put(row, now);
            String kart = cell(row, kartCol);
            if (kart != null && !kart.isBlank()) pit.add(new PitEvent(kart.trim(), now));
            addFieldParticipant(row, fieldParticipants);
        }
    }

    private void addFieldParticipant(
            String row,
            List<FieldStateService.ParticipantUpdate> fieldParticipants
    ) {
        String kart = cell(row, kartCol);
        if (kart == null || kart.isBlank()) return;
        String categoryColor = cssClass(row, kartCol);
        List<String> observedColors = classes.values().stream()
                .map(columns -> columns.get(kartCol))
                .filter(color -> color != null && !color.isBlank())
                .toList();
        String category = ApexCategoryClassifier.categoryFor(categoryColor, observedColors).orElse(null);
        fieldParticipants.add(new FieldStateService.ParticipantUpdate(
                kart.trim(),
                cell(row, teamCol),
                category,
                categoryColor,
                Math.max(lastLap.getOrDefault(row, 0), toInt(cell(row, lapsCol))),
                parseNonNegativeInt(cell(row, pitCountCol)),
                computeInPit(row)));
    }

    private void checkPit(String row, List<PitEvent> pit) {
        boolean now = computeInPit(row);
        Boolean was = inPit.put(row, now);
        boolean unchanged = was != null ? was == now : !now;   // first sighting of a kart on track: nothing to say
        if (unchanged) return;
        String kart = cell(row, kartCol);
        if (kart == null || kart.isBlank()) return;
        pit.add(new PitEvent(kart.trim(), now));
    }

    private void checkPitStopCount(String row, List<PitStopCount> pitCounts) {
        Integer count = parseNonNegativeInt(cell(row, pitCountCol));
        if (count == null) return;
        Integer previous = pitStopCounts.put(row, count);
        if (previous != null && previous.equals(count)) return;
        String kart = cell(row, kartCol);
        if (kart != null && !kart.isBlank()) {
            pitCounts.add(new PitStopCount(kart.trim(), count));
        }
    }

    private static List<TimingComment> parseComments(String html) {
        if (html == null || html.isBlank()) return List.of();
        List<TimingComment> comments = new ArrayList<>();
        Matcher entries = COMMENT_ENTRY.matcher(html);
        while (entries.find()) {
            TimingComment comment = parseComment(entries.group(1));
            if (comment != null) comments.add(comment);
        }
        if (comments.isEmpty() && !html.isBlank()) {
            TimingComment comment = parseComment(html);
            if (comment != null) comments.add(comment);
        }
        return List.copyOf(comments);
    }

    private static TimingComment parseComment(String html) {
        Matcher timeMatch = COMMENT_TIME.matcher(html);
        boolean hasTime = timeMatch.find();
        String time = hasTime ? HtmlUtils.htmlUnescape(timeMatch.group(1)).trim() : "";
        String afterTime = hasTime ? html.substring(timeMatch.end()) : html;

        Matcher flagMatch = COMMENT_FLAG.matcher(html);
        boolean hasFlag = flagMatch.find();
        String flag = hasFlag ? flagMatch.group(1).trim().toLowerCase() : "";
        Matcher kartMatch = NUMBER_ELEMENT.matcher(afterTime);
        String kartNumber = kartMatch.find() ? kartMatch.group(1) : "";

        if (kartNumber.isBlank()) {
            Matcher labeledKart = LABELED_KART.matcher(
                    HtmlUtils.htmlUnescape(HTML_TAG.matcher(afterTime).replaceAll(" ")));
            if (labeledKart.find()) kartNumber = labeledKart.group(1);
        }
        String text = HtmlUtils.htmlUnescape(HTML_TAG.matcher(afterTime).replaceAll(" "))
                .replaceAll("\\s+", " ")
                .trim();
        if (!kartNumber.isBlank()) {
            text = text.replaceFirst("^" + Pattern.quote(kartNumber) + "\\s*", "");
        }
        if (text.isBlank()) return null;
        return new TimingComment(time, flag, kartNumber, text);
    }

    private boolean computeInPit(String row) {
        boolean byStatus = !pitInClass.isEmpty() && pitInClass.equals(cssClass(row, statusCol));
        boolean byTrackTime = !pitTimeClass.isEmpty() && pitTimeClass.equals(cssClass(row, trackCol));
        return byStatus || byTrackTime;
    }

    private ParsedLap lapEvent(String row, long lapTimeMs) {
        if (lapTimeMs <= 0) return null;
        String kart = cell(row, kartCol);
        if (kart == null || kart.isBlank()) return null;   // row not in the grid we know

        int cellLaps = lapsCol >= 0 ? toInt(cell(row, lapsCol)) : 0;
        int previous = lastLap.getOrDefault(row, 0);
        if (lastLapTime.getOrDefault(row, Long.MIN_VALUE) == lapTimeMs) {
            if (!historicalReplay && cellLaps > previous) lastLap.put(row, cellLaps);
            return null;
        }
        boolean correctionForCurrentLap = !historicalReplay
                && previous > 0
                && cellLaps == previous
                && lastLapEvent.getOrDefault(row, 0) == previous
                && lastLapEventCounter.getOrDefault(row, 0) == cellLaps;
        int lapNumber = correctionForCurrentLap
                ? previous
                : !historicalReplay && cellLaps > previous ? cellLaps : previous + 1;
        lastLap.put(row, lapNumber);
        lastLapTime.put(row, lapTimeMs);
        lastLapEvent.put(row, lapNumber);
        lastLapEventCounter.put(row, cellLaps);

        String categoryColor = cssClass(row, kartCol);
        return new ParsedLap(kart.trim(), lapNumber, lapTimeMs,
                categoryColor == null || categoryColor.isBlank() ? null : categoryColor);
    }

    private String cell(String row, int col) {
        Map<Integer, String> r = cells.get(row);
        return r == null ? null : r.get(col);
    }

    private String cssClass(String row, int col) {
        Map<Integer, String> r = classes.get(row);
        return r == null ? null : r.get(col);
    }

    private static int toInt(String s) {
        if (s == null) return 0;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; }
    }

    private static Integer parseNonNegativeInt(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            int count = Integer.parseInt(value.trim());
            return count >= 0 ? count : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
