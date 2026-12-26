package com.karttracker.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

    @Autowired
    private ObjectMapper objectMapper;

    private Cookie authCookie;

    @BeforeEach
    void signIn() throws Exception {
        authCookie = registerAccount();
    }

    private Cookie registerAccount() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType("application/json")
                        .content("{\"email\":\"" + java.util.UUID.randomUUID()
                                + "@example.com\",\"password\":\"correct-horse-42\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String setCookie = result.getResponse().getHeader("Set-Cookie");
        return new Cookie("karttracker_session", setCookie.split(";", 2)[0].split("=", 2)[1]);
    }

    @Test
    void laneSettingsCanBeReadAndUpdatedThroughTheApi() throws Exception {
        mockMvc.perform(get("/api/lanes").cookie(authCookie))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"Blue\",\"Green\",\"Red\"]"));

        mockMvc.perform(put("/api/lanes").cookie(authCookie)
                        .contentType("application/json")
                        .content("{\"lanes\":[\"Solo\"]}"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"Solo\"]"));

        mockMvc.perform(get("/api/lanes").cookie(authCookie))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"Solo\"]"));
    }

    @Test
    void laneSettingsRejectDuplicateNames() throws Exception {
        mockMvc.perform(put("/api/lanes").cookie(authCookie)
                        .contentType("application/json")
                        .content("{\"lanes\":[\"Blue\",\" blue \"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"error\":\"Lane names must be unique\"}"));
    }

    @Test
    void untrackedKartCanBeAddedToAndRemovedFromLaneQueue() throws Exception {
        mockMvc.perform(put("/api/lanes").cookie(authCookie)
                        .contentType("application/json")
                        .content("{\"lanes\":[\"Blue\",\"Green\",\"Red\"]}"))
                .andExpect(status().isOk());

        MvcResult added = mockMvc.perform(post("/api/lanes/queue").cookie(authCookie)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(
                                new LaneSettingsController.LaneKartRequest("Blue"))))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"laneName\":\"Blue\",\"available\":true,\"inBox\":true}", false))
                .andReturn();

        long id = objectMapper.readTree(added.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(delete("/api/lanes/queue/{id}", id).cookie(authCookie))
                .andExpect(status().isNoContent());
    }

    @Test
    void accountDataIsPrivateAndProtectedEndpointsRequireSignIn() throws Exception {
        mockMvc.perform(get("/api/lanes"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/lanes").cookie(authCookie)
                        .contentType("application/json")
                        .content("{\"lanes\":[\"Solo\"]}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/lanes/queue").cookie(authCookie)
                        .contentType("application/json")
                        .content("{\"laneName\":\"Solo\"}"))
                .andExpect(status().isOk());

        Cookie otherAccount = registerAccount();
        mockMvc.perform(get("/api/lanes").cookie(otherAccount))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"Blue\",\"Green\",\"Red\"]"));
        mockMvc.perform(get("/api/lanes/queue").cookie(otherAccount))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        mockMvc.perform(post("/api/auth/logout").cookie(authCookie))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/lanes").cookie(authCookie))
                .andExpect(status().isUnauthorized());
    }
}
