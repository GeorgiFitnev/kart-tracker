package com.karttracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HammerTimingParserTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HammerTimingParser parser = new HammerTimingParser();

    @Test
    void snapshotSeedsLatestLapsAndTracksPitState() throws Exception {
        var result = parser.parse(objectMapper.readTree("""
                {
                  "type": "session_snapshot",
                  "data": {
                    "standings": [
                      {"participant_id":"p42","kart_number":42,"category":"A","laps":5,"last_lap":"1:02.321","in_pits":false},
                      {"participant_id":"p12","kart_number":12,"category":"A","laps":4,"last_lap":"59.750","in_pits":true}
                    ]
                  }
                }
                """));

        assertEquals(2, result.laps().size());
        assertEquals(new HammerTimingParser.ParsedLap("42", 5, 62_321, "A"), result.laps().get(0));
        assertEquals(new HammerTimingParser.ParsedLap("12", 4, 59_750, "A"), result.laps().get(1));
        assertEquals(new HammerTimingParser.PitEvent("12", true), result.pitEvents().get(0));
    }

    @Test
    void lapEventsAndStandingsUpdatesProduceLapsWithoutDuplicatesAndDetectPitTransitions() throws Exception {
        parser.parse(objectMapper.readTree("""
                {"type":"session_snapshot","data":{"standings":[
                  {"participant_id":"p42","kart_number":"42","category":"A","laps":5,"last_lap":"1:02.321","in_pits":false}
                ]}}
                """));

        var lap = parser.parse(objectMapper.readTree("""
                {"type":"lap_recorded","data":{
                  "participant_id":"p42","lap_number":6,"lap_time":"1:03.004"
                }}
                """));
        assertEquals(new HammerTimingParser.ParsedLap("42", 6, 63_004, "A"), lap.laps().get(0));

        var entry = parser.parse(objectMapper.readTree("""
                {"type":"standings_delta","data":{"changes":[
                  {"participant_id":"p42","kart_number":"42","category":"A","laps":6,"last_lap":"1:03.004","in_pits":true}
                ]}}
                """));
        assertTrue(entry.laps().isEmpty());
        assertEquals(new HammerTimingParser.PitEvent("42", true), entry.pitEvents().get(0));

        var exit = parser.parse(objectMapper.readTree("""
                {"type":"standings_delta","data":{"changes":[
                  {"participant_id":"p42","kart_number":"42","laps":6,"in_pits":false}
                ]}}
                """));
        assertEquals(new HammerTimingParser.PitEvent("42", false), exit.pitEvents().get(0));
    }

    @Test
    void ignoresUnrelatedEventsAndInvalidLapTimes() throws Exception {
        var unrelated = parser.parse(objectMapper.readTree("""
                {"type":"time_sync","data":{"remaining_seconds":30}}
                """));
        assertTrue(unrelated.laps().isEmpty());
        assertTrue(unrelated.pitEvents().isEmpty());

        var invalidTime = parser.parse(objectMapper.readTree("""
                {"type":"lap_recorded","data":{
                  "participant_id":"p42","kart_number":"42","lap_number":1,"lap_time":"OUT"
                }}
                """));
        assertTrue(invalidTime.laps().isEmpty());
    }
}
