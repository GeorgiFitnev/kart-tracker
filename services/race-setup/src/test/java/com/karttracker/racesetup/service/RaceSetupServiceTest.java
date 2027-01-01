package com.karttracker.racesetup.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.racesetup.model.RaceSetup;
import com.karttracker.racesetup.repository.RaceSetupRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RaceSetupServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RaceSetupRepository repository = mock(RaceSetupRepository.class);
    private RaceBlueprintService blueprintService;
    private RaceSetupService service;

    @BeforeEach
    void setUp() {
        blueprintService = new RaceBlueprintService(objectMapper);
        blueprintService.load();
        service = new RaceSetupService(repository, blueprintService, objectMapper);
    }

    @Test
    void initializesDefaultsFromTheSelectedBlueprint() throws Exception {
        when(repository.findById("session")).thenReturn(Optional.empty());
        when(repository.save(any(RaceSetup.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RaceSetup setup = service.initialize("session", 6);

        assertEquals("session", setup.getSessionId());
        assertEquals(6, setup.getDurationHours());
        assertEquals("keb-2025", setup.getBlueprintId());
        assertEquals(blueprintService.getRace(6).path("mandatoryPitStops").path("PRO").asInt(),
                objectMapper.readTree(setup.getCategoryOverridesJson())
                        .path("PRO").path("mandatoryStops").asInt());
    }

    @Test
    void rejectsDurationsMissingFromTheBlueprint() {
        when(repository.findById("session")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> service.initialize("session", 2));
    }

    @Test
    void initializesNonKebRacesWithEditableManualDefaults() throws Exception {
        when(repository.findById("manual-session")).thenReturn(Optional.empty());
        when(repository.save(any(RaceSetup.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RaceSetup setup = service.initialize("manual-session", 5, false);

        assertEquals(5, setup.getDurationHours());
        assertEquals("manual", setup.getBlueprintId());
        var defaults = objectMapper.readTree(setup.getCategoryOverridesJson());
        assertEquals(0, defaults.path("PRO").path("mandatoryStops").asInt());
        assertEquals(0, defaults.path("GOLD").path("maxStintMinutes").asInt());
    }

    @Test
    void manualSetupAcceptsDurationsOutsideTheKebBlueprint() {
        when(repository.findById("manual-session")).thenReturn(Optional.empty());
        when(repository.save(any(RaceSetup.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RaceSetup setup = service.update("manual-session", 5, objectMapper.createObjectNode(), null, false);

        assertEquals(5, setup.getDurationHours());
        assertEquals("manual", setup.getBlueprintId());
    }
}
