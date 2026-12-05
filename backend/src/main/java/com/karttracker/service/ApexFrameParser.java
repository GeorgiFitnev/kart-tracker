package com.karttracker.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 *        no = kart number, dr = team, llp = last lap, blp = best lap,
 *        tlp = total laps, otr = time on track, pit = pit stop count
 *    Every other cell has data-id="r{rowId}c{col}". Row ids are internal, the kart number is a cell.
 *  - Afterwards the server streams single-cell updates:   r{rowId}c{col}|{cssClass}|{value}
 *  - When a kart completes a lap it sends   r{rowId}|*|{lapTimeMs}|   (lap time as integer milliseconds).
 *    The lap counter cell (tlp) is usually updated in the same message, before the "*" line.
 *
 * A lap is emitted on each "*" line. The lap number is taken from the tlp cell; if that cell has not been
 * updated yet, it is the previous lap number + 1.
 */
public class ApexFrameParser {

    public record ParsedLap(String kartNumber, int lapNumber, long lapTimeMs) {}

    private static final int DEFAULT_KART_COL = 3;
    private static final int DEFAULT_LAPS_COL = 9;

    private static final Pattern HEADER_CELL = Pattern.compile("data-id=\"c(\\d+)\"\\s+data-type=\"([^\"]*)\"");
    private static final Pattern GRID_CELL   = Pattern.compile("data-id=\"r(\\d+)c(\\d+)\"[^>]*>([^<]*)<");
    private static final Pattern CELL_UPDATE = Pattern.compile("^r(\\d+)c(\\d+)\\|([^|]*)\\|(.*)$");
    private static final Pattern LAP_EVENT   = Pattern.compile("^r(\\d+)\\|\\*\\|(\\d+)(?:\\|.*)?$");

    private int kartCol = DEFAULT_KART_COL;
    private int lapsCol = DEFAULT_LAPS_COL;

    /** rowId -> (column -> value) */
    private final Map<String, Map<Integer, String>> cells = new HashMap<>();
    /** rowId -> last lap number we have seen/emitted */
    private final Map<String, Integer> lastLap = new HashMap<>();

    /** Forget everything (call on every new connection). */
    public synchronized void reset() {
        cells.clear();
        lastLap.clear();
        kartCol = DEFAULT_KART_COL;
        lapsCol = DEFAULT_LAPS_COL;
    }

    /** Process one WebSocket text message; returns the laps completed in it (usually 0 or 1). */
    public synchronized List<ParsedLap> parse(String message) {
        List<ParsedLap> laps = new ArrayList<>();
        if (message == null || message.isEmpty()) return laps;

        for (String line : message.split("\\r?\\n")) {
            if (line.isEmpty()) continue;

            if (line.startsWith("init|")) {
                cells.clear();
                continue;
            }
            if (line.startsWith("grid|")) {
                loadGrid(line);
                continue;
            }
            if (line.charAt(0) != 'r') continue;

            Matcher m = CELL_UPDATE.matcher(line);
            if (m.matches()) {
                cells.computeIfAbsent(m.group(1), k -> new HashMap<>())
                     .put(Integer.parseInt(m.group(2)), m.group(4).trim());
                continue;
            }

            m = LAP_EVENT.matcher(line);
            if (m.matches()) {
                ParsedLap lap = lapEvent(m.group(1), Long.parseLong(m.group(2)));
                if (lap != null) laps.add(lap);
            }
        }
        return laps;
    }

    // ── internals ────────────────────────────────────────────────────────────

    private void loadGrid(String line) {
        String[] parts = line.split("\\|", 3);   // grid | (empty) | <html>
        String html = parts.length > 2 ? parts[2] : "";

        kartCol = DEFAULT_KART_COL;
        lapsCol = DEFAULT_LAPS_COL;
        Matcher h = HEADER_CELL.matcher(html);
        while (h.find()) {
            String type = h.group(2);
            if (type.equals("no"))  kartCol = Integer.parseInt(h.group(1));
            if (type.equals("tlp")) lapsCol = Integer.parseInt(h.group(1));
        }

        cells.clear();
        Matcher c = GRID_CELL.matcher(html);
        while (c.find()) {
            cells.computeIfAbsent(c.group(1), k -> new HashMap<>())
                 .put(Integer.parseInt(c.group(2)), c.group(3).trim());
        }

        // Seed lap counters so the first lap after connecting gets the right number
        for (String row : cells.keySet()) {
            lastLap.merge(row, toInt(cell(row, lapsCol)), Math::max);
        }
    }

    private ParsedLap lapEvent(String row, long lapTimeMs) {
        if (lapTimeMs <= 0) return null;
        String kart = cell(row, kartCol);
        if (kart == null || kart.isBlank()) return null;   // row not in the grid we know

        int cellLaps = toInt(cell(row, lapsCol));
        int previous = lastLap.getOrDefault(row, 0);
        int lapNumber = cellLaps > previous ? cellLaps : previous + 1;
        lastLap.put(row, lapNumber);

        return new ParsedLap(kart.trim(), lapNumber, lapTimeMs);
    }

    private String cell(String row, int col) {
        Map<Integer, String> r = cells.get(row);
        return r == null ? null : r.get(col);
    }

    private static int toInt(String s) {
        if (s == null) return 0;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; }
    }
}
