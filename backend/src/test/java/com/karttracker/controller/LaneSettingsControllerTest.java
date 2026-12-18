package com.karttracker.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:lane-settings-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class LaneSettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void laneSettingsCanBeReadAndUpdatedThroughTheApi() throws Exception {
        mockMvc.perform(get("/api/lanes"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"Blue\",\"Green\",\"Red\"]"));

        mockMvc.perform(put("/api/lanes")
                        .contentType("application/json")
                        .content("{\"lanes\":[\"Solo\"]}"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"Solo\"]"));

        mockMvc.perform(get("/api/lanes"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"Solo\"]"));
    }

    @Test
    void laneSettingsRejectDuplicateNames() throws Exception {
        mockMvc.perform(put("/api/lanes")
                        .contentType("application/json")
                        .content("{\"lanes\":[\"Blue\",\" blue \"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"error\":\"Lane names must be unique\"}"));
    }
}
