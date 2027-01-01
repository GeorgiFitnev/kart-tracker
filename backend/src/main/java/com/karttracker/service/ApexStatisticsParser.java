package com.karttracker.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses the lap rows returned by Apex Timing's Statistics request. */
final class ApexStatisticsParser {

    record ParsedLap(int lapNumber, long lapTimeMs) {}
    record PitRow(
            int stopNumber,
            int lapNumber,
            List<String> rawColumns,
            String entryClock,
            String exitClock,
            String driverName,
            long lapTimeMs) {}

    private static final Pattern LAP_ROW = Pattern.compile(
            "^D(\\d+)\\.L(\\d+)#([^|]*)\\|([^|]*)\\|([^|]*)\\|([^|\\r\\n]*)$");

    private ApexStatisticsParser() {}

    static List<ParsedLap> parseLapRows(String response, String expectedRowId) {
        if (response == null || expectedRowId == null || expectedRowId.isBlank()) return List.of();

        List<ParsedLap> laps = new ArrayList<>();
        for (String line : response.split("\\r?\\n")) {
            Matcher row = LAP_ROW.matcher(line.trim());
            if (!row.matches() || !expectedRowId.equals(row.group(1))) continue;

            int lapNumber = parseInt(row.group(2));
            long lapTimeMs = parseLong(row.group(6));
            if (lapNumber > 0 && lapTimeMs > 0) {
                laps.add(new ParsedLap(lapNumber, lapTimeMs));
            }
        }
        laps.sort(Comparator.comparingInt(ParsedLap::lapNumber));
        return List.copyOf(laps);
    }

    /**
     * Parses the provider's Pits section. The real Apex response is pipe/line oriented:
     * stop number, lap number, entry clock, exit clock, driver, lap-clock, and lap time.
     * Raw values are retained because the meaning of partial/provider-specific columns is
     * established by the statistics response rather than inferred here.
     */
    static List<PitRow> parsePitRows(String response, String expectedRowId) {
        if (response == null || response.isBlank()) return List.of();
        List<PitRow> rows = new ArrayList<>();
        boolean pitsSection = response.toLowerCase().contains("pits");
        for (String line : response.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.toLowerCase().contains("pits")) continue;
            Matcher numbered = Pattern.compile(
                    "(?:D" + Pattern.quote(expectedRowId == null ? "" : expectedRowId)
                            + "\\.)?P(?:IT)?(?:[|#])?(\\d+)[^\\d]*(\\d+)\\|([^|]*)\\|([^|]*)\\|([^|]*)\\|([^|]*)",
                    Pattern.CASE_INSENSITIVE).matcher(trimmed);
            if (numbered.find()) {
                int stop = parseInt(numbered.group(1));
                int lap = parseInt(numbered.group(2));
                String entry = numbered.group(3).trim();
                String exit = numbered.group(4).trim();
                String driver = numbered.group(5).trim();
                String lapTime = numbered.group(6).trim();
                long ms = parseLapTime(lapTime);
                if (stop > 0 && lap > 0 && ms > 0) {
                    rows.add(new PitRow(stop, lap, List.of(
                            Integer.toString(stop), Integer.toString(lap), entry, exit, driver, lapTime),
                            entry, exit, driver, ms));
                }
                continue;
            }
            String[] columns = trimmed.replaceFirst("^D\\d+\\.P\\d+#?", "")
                    .replaceAll("[|;]", "|").split("\\|");
            if (columns.length < 2 && pitsSection) columns = trimmed.split("\\s+");
            if (!pitsSection || columns.length < 2) continue;
            int stop = parseInt(columns[0]);
            int lap = parseInt(columns[1]);
            long ms = columns.length >= 3 ? parseLapTime(columns[columns.length - 1]) : 0;
            if (stop > 0 && lap > 0 && ms > 0) {
                List<String> raw = java.util.Arrays.stream(columns)
                        .map(String::trim).toList();
                String entry = raw.size() > 2 ? raw.get(2) : "";
                String exit = raw.size() > 3 ? raw.get(3) : "";
                String driver = raw.size() > 4 ? raw.get(4) : "";
                rows.add(new PitRow(stop, lap, raw, entry, exit, driver, ms));
            }
        }
        rows.sort(Comparator.comparingInt(PitRow::stopNumber));
        return List.copyOf(rows);
    }

    static Long pitDurationMs(PitRow row) {
        long entryMs = parseRaceClockMs(row.entryClock());
        long exitMs = parseRaceClockMs(row.exitClock());
        return entryMs >= 0 && exitMs > entryMs ? exitMs - entryMs : null;
    }

    private static long parseRaceClockMs(String value) {
        if (value == null) return -1;
        Matcher clock = Pattern.compile("^(\\d+):(\\d{2}):(\\d{2})(?:\\.(\\d{1,3}))?$")
                .matcher(value.trim());
        if (!clock.matches()) return -1;

        long hours = Long.parseLong(clock.group(1));
        long minutes = Long.parseLong(clock.group(2));
        long seconds = Long.parseLong(clock.group(3));
        if (minutes > 59 || seconds > 59) return -1;
        long millis = clock.group(4) == null
                ? 0
                : Long.parseLong((clock.group(4) + "00").substring(0, 3));
        return ((hours * 60 + minutes) * 60 + seconds) * 1_000 + millis;
    }

    private static long parseLapTime(String value) {
        String text = value.trim();
        Matcher clock = Pattern.compile("(\\d+):(\\d{2})\\.(\\d{3})").matcher(text);
        if (clock.find()) {
            return Long.parseLong(clock.group(1)) * 60_000L
                    + Long.parseLong(clock.group(2)) * 1_000L
                    + Long.parseLong(clock.group(3));
        }
        long digits = parseLong(text);
        return digits >= 1_000_000 ? digits : digits;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
