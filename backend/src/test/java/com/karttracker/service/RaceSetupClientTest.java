package com.karttracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class RaceSetupClientTest {

    @Test
    void sendsInternalTokenAndMapsNoContentToMissingSetup() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RaceSetupClient client = new RaceSetupClient(
                builder, new ObjectMapper(), "http://race-setup", "test-token");
        server.expect(requestTo("http://race-setup/internal/race-setups/session"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Token", "test-token"))
                .andRespond(withNoContent());

        assertNull(client.findSetup("session"));
        server.verify();
    }

    @Test
    void translatesServiceValidationErrorsForTheExistingApiContract() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RaceSetupClient client = new RaceSetupClient(
                builder, new ObjectMapper(), "http://race-setup", "test-token");
        server.expect(requestTo("http://race-setup/internal/race-setups/session"))
                .andExpect(method(HttpMethod.PUT))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"Race duration is required\"}"));

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> client.update("session", new RaceSetupClient.UpdateRequest(null, null, null, false)));

        assertEquals("Race duration is required", exception.getMessage());
        server.verify();
    }
}
