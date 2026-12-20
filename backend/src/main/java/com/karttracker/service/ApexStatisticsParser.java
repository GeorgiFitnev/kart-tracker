package com.karttracker.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses the lap rows returned by Apex Timing's Statistics request. */
final class ApexStatisticsParser {

    record ParsedLap(int lapNumber, long lapTimeMs) {}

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
