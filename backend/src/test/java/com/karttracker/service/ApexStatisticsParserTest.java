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
}
