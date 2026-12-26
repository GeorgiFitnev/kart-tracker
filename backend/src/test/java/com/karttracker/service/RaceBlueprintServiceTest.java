package com.karttracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RaceBlueprintServiceTest {

    private RaceBlueprintService service;

    @BeforeEach
    void setUp() {
        service = new RaceBlueprintService(new ObjectMapper());
        service.load();
    }

    @Test
    void loadsEverySuppliedRaceDuration() {
        assertTrue(service.exists(3));
        assertTrue(service.exists(4));
        assertTrue(service.exists(6));
        assertTrue(service.exists(7));
        assertTrue(service.exists(8));
        assertTrue(service.exists(12));
        assertTrue(service.exists(24));
        assertEquals(7, service.getRaceDurations().size());
    }

    @Test
    void exposesCategoryMandatoryStopsAndStintLimits() {
        var race = service.getRace(6);
        assertEquals(13, race.path("mandatoryPitStops").path("PRO").asInt());
        assertEquals(40, race.path("stintMinutes").path("max").asInt());
        assertEquals(30, race.path("stintMinutes").path("firstStintMax").path("SILVER").asInt());
    }
}
