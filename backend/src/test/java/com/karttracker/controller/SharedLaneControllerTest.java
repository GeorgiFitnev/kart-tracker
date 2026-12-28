package com.karttracker.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.AuthService;
import com.karttracker.service.LaneQueueService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shared-lanes-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class SharedLaneControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RaceSessionRepository raceSessionRepository;

    @Autowired
    private AuthService authService;

    @Autowired
    private LaneQueueService laneQueueService;

    private Cookie ownerCookie;
    private String ownerId;
    private RaceSession session;

    @BeforeEach
    void setUp() throws Exception {
        ownerCookie = registerAccount();
        ownerId = authService.authenticate(ownerCookie.getValue()).getId();
        session = saveActiveSession(ownerId);
    }

    @Test
    void shareLinkAllowsOnlyItsSessionsLaneQueueAndCanBeRevoked() throws Exception {
        RaceSession anotherTeamSession = saveActiveSession(UUID.randomUUID().toString());

        MvcResult shareResponse = mockMvc.perform(post("/api/lanes/share/{id}", session.getId())
                        .cookie(ownerCookie))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(shareResponse.getResponse().getContentAsString())
                .get("token").asText();

        mockMvc.perform(get("/api/lanes/shared/state").header("X-Lane-Share-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionName").value(session.getName()))
                .andExpect(jsonPath("$.laneKarts").isEmpty())
                .andExpect(jsonPath("$.timingUrl").doesNotExist());

        mockMvc.perform(post("/api/lanes/shared/queue").header("X-Lane-Share-Token", token)
                        .contentType("application/json")
                        .content("{\"laneName\":\"Blue\"}"))
                .andExpect(status().isOk());

        laneQueueService.addKart(anotherTeamSession.getId(), "Green");

        mockMvc.perform(get("/api/lanes/shared/state").header("X-Lane-Share-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.laneKarts.length()").value(1));

        MvcResult entry = mockMvc.perform(post("/api/pit/enter")
                        .cookie(ownerCookie)
                        .contentType("application/json")
                        .content("{\"sessionId\":\"" + session.getId() + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        long stopId = objectMapper.readTree(entry.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(putSharedAssignment(token, stopId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigned").value(true));

        mockMvc.perform(get("/api/lanes/shared/state").header("X-Lane-Share-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.laneKarts.length()").value(2))
                .andExpect(jsonPath("$.pitStops[0].prePitAvgMs").doesNotExist());

        mockMvc.perform(delete("/api/lanes/share/{id}", session.getId()).cookie(ownerCookie))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/lanes/shared/state").header("X-Lane-Share-Token", token))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/lanes/shared/state")
                        .header("X-Lane-Share-Token", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void shareLinkIsInvalidatedWhenItsSessionFinishes() throws Exception {
        String token = createShareToken();

        mockMvc.perform(post("/api/sessions/{id}/finish", session.getId()).cookie(ownerCookie))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/lanes/shared/state").header("X-Lane-Share-Token", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherAccountCannotCreateOrRevokeTheSessionShare() throws Exception {
        Cookie otherAccount = registerAccount();
        mockMvc.perform(post("/api/lanes/share/{id}", session.getId()).cookie(otherAccount))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/lanes/share/{id}", session.getId()).cookie(otherAccount))
                .andExpect(status().isNotFound());
    }

    private String createShareToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/lanes/share/{id}", session.getId())
                        .cookie(ownerCookie))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode payload = objectMapper.readTree(result.getResponse().getContentAsString());
        return payload.get("token").asText();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder putSharedAssignment(
            String token, long stopId) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                        "/api/lanes/shared/stops/{stopId}", stopId)
                .header("X-Lane-Share-Token", token)
                .contentType("application/json")
                .content("{\"laneName\":\"Blue\"}");
    }

    private RaceSession saveActiveSession(String accountId) {
        RaceSession item = RaceSession.builder()
                .id(UUID.randomUUID().toString())
                .ownerId(accountId)
                .name("Shared lane test")
                .kartNumber("42")
                .status(RaceSession.SessionStatus.ACTIVE)
                .timingSource(Lap.TimingSource.MANUAL)
                .createdAt(Instant.now())
                .startedAt(Instant.now())
                .build();
        return raceSessionRepository.save(item);
    }

    private Cookie registerAccount() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType("application/json")
                        .content("{\"email\":\"" + UUID.randomUUID()
                                + "@example.com\",\"password\":\"correct-horse-42\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String setCookie = result.getResponse().getHeader("Set-Cookie");
        return new Cookie("karttracker_session", setCookie.split(";", 2)[0].split("=", 2)[1]);
    }
}
