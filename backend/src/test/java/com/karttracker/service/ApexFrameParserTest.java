package com.karttracker.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sample data is trimmed from a real capture of live-data.apex-timing.com:8013 (lemans-karting2). */
class ApexFrameParserTest {

    private static final String INIT = """
            init|r|
            title1||3H OPEN KART
            grid||<tbody><tr data-id="r0" class="head" data-pos="0"><td data-id="c1" data-type="rk" data-pr="1">Clt</td><td data-id="c2" data-type="sta" data-pr="1"></td><td data-id="c3" data-type="no" data-pr="1">Kart</td><td data-id="c4" data-type="dr" data-pr="1">Equipe</td><td data-id="c5" data-type="llp" data-pr="2">Dernier T.</td><td data-id="c9" data-type="tlp" data-pr="5">Tours</td><td data-id="c10" data-type="otr" data-pr="2">En piste</td><td data-id="c11" data-type="pit" data-pr="2">Stands</td></tr><tr data-id="r95465" data-pos="24"><td class="rk"><div><p data-id="r95465c1" class="">24</p></div></td><td data-id="r95465c2" class="si"></td><td class="no"><div data-id="r95465c3" class="no8">32</div></td><td data-id="r95465c4" class="dr">LES 100 FREIN</td><td data-id="r95465c5" class="ti">1:02.295</td><td data-id="r95465c9" class="in">14</td><td data-id="r95465c10" class="to">16.</td><td data-id="r95465c11" class="in">1</td></tr><tr data-id="r95469" data-pos="29"><td class="rk"><div><p data-id="r95469c1" class="">29</p></div></td><td data-id="r95469c2" class="sr"></td><td class="no"><div data-id="r95469c3" class="no16">19</div></td><td data-id="r95469c4" class="dr">KARTMANS</td><td data-id="r95469c5" class="tn">1:01.619</td><td data-id="r95469c9" class="in">12</td><td data-id="r95469c10" class="in">0:03</td><td data-id="r95469c11" class="in">2</td></tr><tr data-id="r95480" data-pos="16"><td class="rk"><div><p data-id="r95480c1" class="">16</p></div></td><td data-id="r95480c2" class="in"></td><td class="no"><div data-id="r95480c3" class="no8">24</div></td><td data-id="r95480c4" class="dr">KARTING CENTER TOURS 2</td><td data-id="r95480c5" class="ti">1:00.124</td><td data-id="r95480c9" class="in">15</td><td data-id="r95480c10" class="in">0:16</td><td data-id="r95480c11" class="in"></td></tr></tbody>
            msg||
            """;

    private ApexFrameParser initialised() {
        ApexFrameParser p = new ApexFrameParser();
        assertTrue(p.parse(INIT).isEmpty());   // the grid itself never yields laps
        return p;
    }

    // ── laps ─────────────────────────────────────────────────────────────────

    @Test
    void lapTimeComesFromStarLineAndLapNumberFromCounterCell() {
        ApexFrameParser p = initialised();
        List<ApexFrameParser.ParsedLap> laps = p.parse(
                "r95480c2|su|\nr95480c5|ti|1:01.123\nr95480c9|in|16\nr95457c1||16\nr95480|*|61123|\nr95480|#|15");
        assertEquals(1, laps.size());
        assertEquals("24", laps.get(0).kartNumber());
        assertEquals(16, laps.get(0).lapNumber());
        assertEquals(61123L, laps.get(0).lapTimeMs());
        assertEquals("no8", laps.get(0).categoryColor());
    }

    @Test
    void lapNumberFallsBackToPreviousPlusOneWhenCounterNotUpdatedYet() {
        ApexFrameParser p = initialised();
        assertEquals(16, p.parse("r95480|*|61123|").get(0).lapNumber());   // grid said 15
        assertEquals(17, p.parse("r95480|*|60500|").get(0).lapNumber());
        p.parse("r95480c9|in|17");                                           // late counter update
        assertEquals(18, p.parse("r95480|*|59900|").get(0).lapNumber());
    }

    @Test
    void repeatedLapEventDoesNotCreateAnotherLap() {
        ApexFrameParser p = initialised();

        p.parse("r95480c9|in|16");
        assertEquals(16, p.parse("r95480|*|55937|").get(0).lapNumber());
        p.parse("r95480c9|in|17");
        assertTrue(p.parse("r95480|*|55937|").isEmpty());
        assertEquals(18, p.parse("r95480|*|55938|").get(0).lapNumber());
    }

    @Test
    void changedTimeWithUnchangedLapCounterCorrectsCurrentLapInsteadOfCreatingDuplicateNumber() {
        ApexFrameParser p = initialised();

        assertEquals(16, p.parse("r95480c9|in|16\nr95480|*|55937|").get(0).lapNumber());
        ApexFrameParser.ParsedLap correction = p.parse("r95480|*|56001|").get(0);

        assertEquals(16, correction.lapNumber());
        assertEquals(56001L, correction.lapTimeMs());
    }

    @Test
    void severalKartsInOneMessage() {
        ApexFrameParser p = initialised();
        List<ApexFrameParser.ParsedLap> laps = p.parse("r95480|*|61123|\nr95469|*|123160|");
        assertEquals(2, laps.size());
        assertEquals("24", laps.get(0).kartNumber());
        assertEquals("19", laps.get(1).kartNumber());
        assertEquals(13, laps.get(1).lapNumber());
        assertEquals(123160L, laps.get(1).lapTimeMs());
    }

    @Test
    void ignoresUnknownRowsAndNonLapFrames() {
        ApexFrameParser p = initialised();
        assertTrue(p.parse("r1|*|1000|").isEmpty());
        assertTrue(p.parse("r95480c2|su|\nr95480|#|15\ndyn1|countdown|9837331\ncss|no8|color:#fff").isEmpty());
        assertTrue(p.parse("").isEmpty());
    }

    @Test
    void columnsAreLocatedByHeaderType() {
        ApexFrameParser p = new ApexFrameParser();
        p.parse("grid||<tbody><tr data-id=\"r0\" class=\"head\"><td data-id=\"c4\" data-type=\"no\">Kart</td>"
                + "<td data-id=\"c10\" data-type=\"tlp\">Laps</td></tr><tr data-id=\"r7\">"
                + "<td data-id=\"r7c4\" class=\"no8\">5</td><td data-id=\"r7c10\" class=\"in\">3</td></tr></tbody>");
        List<ApexFrameParser.ParsedLap> laps = p.parse("r7|*|70000|");
        assertEquals("5", laps.get(0).kartNumber());
        assertEquals(4, laps.get(0).lapNumber());
    }

    @Test
    void missingLapCounterDoesNotTreatTrackTimeAsLapNumber() {
        ApexFrameParser p = new ApexFrameParser();
        p.parse("grid||<tbody><tr><td data-id=\"c3\" data-type=\"no\">Kart</td>"
                + "<td data-id=\"c9\" data-type=\"otr\">Track time</td></tr><tr>"
                + "<td data-id=\"r7c3\" class=\"no8\">51</td><td data-id=\"r7c9\" class=\"in\">45</td>"
                + "</tr></tbody>");

        assertEquals(1, p.parse("r7|*|70000|").get(0).lapNumber());
        assertEquals(2, p.parse("r7|*|71000|").get(0).lapNumber());
    }

    @Test
    void historicalReplayCountsFromRaceStartInsteadOfCurrentGridCounter() {
        ApexFrameParser p = initialised();
        p.beginHistoricalReplay();

        assertEquals(1, p.parse("r95480|*|70000|").get(0).lapNumber());
        assertTrue(p.parse("r95480|*|70000|").isEmpty());
        assertEquals(2, p.parse("r95480|*|71000|").get(0).lapNumber());

        p.endHistoricalReplay();
        p.parse("r95480c9|in|17");
        assertEquals(17, p.parse("r95480|*|72000|").get(0).lapNumber());
    }

    @Test
    void categoryColorComesFromTheKartNumberCellClass() {
        ApexFrameParser p = initialised();
        p.parse("r95480c3|no16|24");

        assertEquals("no16", p.parse("r95480|*|70000|").get(0).categoryColor());
    }

    @Test
    void readsTeamNamesFromTheDriverColumn() {
        ApexFrameParser p = initialised();

        assertEquals("KARTING CENTER TOURS 2", p.teamNameForKart("24").orElseThrow());
        assertTrue(p.teamNameForKart("999").isEmpty());
    }

    @Test
    void parsesLocalizedCommentEntriesWithoutDependingOnTheirHeaderLabel() {
        ApexFrameParser parser = new ApexFrameParser();
        ApexFrameParser.Result result = parser.parseFrame(
                "com||<p><b>13:38</b><span data-flag=\"red\"></span>"
                        + "<span class=\"no16\">22</span>Penalty - 1 lap</p>"
                        + "<p><b>09:56</b><span data-flag=\"green\"></span>Start</p>");

        assertEquals(List.of(
                        new ApexFrameParser.TimingComment("13:38", "red", "22", "Penalty - 1 lap"),
                        new ApexFrameParser.TimingComment("09:56", "green", "", "Start")),
                result.comments());
    }

    @Test
    void resolvesSelectedKartToItsStatisticsRowAndCategoryColor() {
        ApexFrameParser p = initialised();

        assertEquals(new ApexFrameParser.KartInfo("95480", "no8"), p.kartInfoFor("24").orElseThrow());
        assertTrue(p.kartInfoFor("999").isEmpty());
    }

    @Test
    void historicalProgressSeedsLiveLapNumberWhenGridCounterIsBehind() {
        ApexFrameParser p = initialised();
        p.seedLapProgressForKart("24", 22, 70_000L);

        assertTrue(p.parse("r95480|*|70000|").isEmpty());
        List<ApexFrameParser.ParsedLap> laps = p.parse("r95480|*|71000|");

        assertEquals(1, laps.size());
        assertEquals(23, laps.get(0).lapNumber());
    }

    // ── pit detection ────────────────────────────────────────────────────────

    private static boolean hasEvent(List<ApexFrameParser.PitEvent> events, String kart, boolean entering) {
        return events.contains(new ApexFrameParser.PitEvent(kart, entering));
    }

    @Test
    void gridReportsPitStateOfEveryKartOnce() {
        ApexFrameParser p = new ApexFrameParser();
        ApexFrameParser.Result result = p.parseFrame(INIT);
        List<ApexFrameParser.PitEvent> events = result.pitEvents();
        assertEquals(3, events.size());
        assertTrue(hasEvent(events, "32", true));    // in the pit: status class si and time class to
        assertTrue(hasEvent(events, "24", false));
        assertTrue(hasEvent(events, "19", false));
        assertTrue(result.pitStopCounts().contains(new ApexFrameParser.PitStopCount("32", 1)));
        assertTrue(result.pitStopCounts().contains(new ApexFrameParser.PitStopCount("19", 2)));
    }

    @Test
    void pitStopCountUpdatesAreReportedOnlyWhenTheCountChanges() {
        ApexFrameParser p = initialised();

        assertEquals(List.of(new ApexFrameParser.PitStopCount("24", 3)),
                p.parseFrame("r95480c11|in|3").pitStopCounts());
        assertTrue(p.parseFrame("r95480c11|in|3").pitStopCounts().isEmpty());
        assertEquals(List.of(new ApexFrameParser.PitStopCount("24", 4)),
                p.parseFrame("r95480c11|in|4").pitStopCounts());
    }

    @Test
    void entryAndExitAreDetectedFromTheStatusCell() {
        ApexFrameParser p = initialised();
        assertEquals(List.of(new ApexFrameParser.PitEvent("24", true)), p.parseFrame("r95480c2|si|").pitEvents());
        assertTrue(p.parseFrame("r95480c2|si|").pitEvents().isEmpty());          // repeated frame: no new event
        assertEquals(List.of(new ApexFrameParser.PitEvent("24", false)), p.parseFrame("r95480c2|sr|").pitEvents());
    }

    @Test
    void trackTimeCellAloneAlsoMarksThePit() {
        ApexFrameParser p = initialised();
        assertEquals(List.of(new ApexFrameParser.PitEvent("24", true)), p.parseFrame("r95480c10|to|12.").pitEvents());
        assertEquals(List.of(new ApexFrameParser.PitEvent("24", false)), p.parseFrame("r95480c10|in|0:00").pitEvents());
    }

    @Test
    void positionArrowWhileStillInPitDoesNotEndTheStop() {
        ApexFrameParser p = initialised();                                       // kart 32 is in the pit (si + to)
        assertTrue(p.parseFrame("r95465c2|sd|").pitEvents().isEmpty());          // status flips to "down arrow", timer still "to"
        assertEquals(List.of(new ApexFrameParser.PitEvent("32", false)), p.parseFrame("r95465c10|in|0:00").pitEvents());
    }

    @Test
    void ordinaryStatusChangesAreNotPitEvents() {
        ApexFrameParser p = initialised();
        assertTrue(p.parseFrame("r95480c2|su|\nr95480c2|sd|\nr95480c2|sr|").pitEvents().isEmpty());
    }

    @Test
    void pitClassNamesAreConfigurable() {
        ApexFrameParser p = new ApexFrameParser("xx", "");
        p.parseFrame(INIT);
        assertEquals(List.of(new ApexFrameParser.PitEvent("24", true)), p.parseFrame("r95480c2|xx|").pitEvents());
        assertTrue(p.parseFrame("r95480c10|to|5.").pitEvents().isEmpty());       // time-class signal switched off
    }
}
