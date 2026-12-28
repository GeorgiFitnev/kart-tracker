package com.karttracker.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApexStatisticsParserTest {

    @Test
    void parsesLapRowsForTheSelectedKartInLapOrder() {
        String response = """
                D95480.L2#30000|30000|10000|70000r
                D95469.L1#31000|31000|30000|92000
                D95480.L1#32000|32000|30000|94000
                """;

        assertEquals(List.of(
                        new ApexStatisticsParser.ParsedLap(1, 94_000L),
                        new ApexStatisticsParser.ParsedLap(2, 70_000L)),
                ApexStatisticsParser.parseLapRows(response, "95480"));
    }

    @Test
    void parsesProviderPitRowsAndRetainsRawColumns() {
        String response = """
                Pits
                1|54|00:59:09|00:59:09|Fake Driver|3:00.825
                """;
        List<ApexStatisticsParser.PitRow> rows =
                ApexStatisticsParser.parsePitRows(response, "95480");
        assertEquals(1, rows.size());
        assertEquals(1, rows.get(0).stopNumber());
        assertEquals(54, rows.get(0).lapNumber());
        assertEquals("Fake Driver", rows.get(0).driverName());
        assertEquals(180_825L, rows.get(0).lapTimeMs());
        assertEquals(List.of("1", "54", "00:59:09", "00:59:09", "Fake Driver", "3:00.825"),
                rows.get(0).rawColumns());
    }
}
