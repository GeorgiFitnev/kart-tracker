package com.karttracker.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherServiceClientTest {

    @Test
    void forwardsForecastRequestsWithTheInternalToken() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WeatherServiceClient client = new WeatherServiceClient(builder, "http://weather", "secret");
        server.expect(requestTo("http://weather/internal/weather/forecast?latitude=41.9&longitude=25.5"))
                .andExpect(header("X-Internal-Service-Token", "secret"))
                .andExpect(queryParam("latitude", "41.9"))
                .andExpect(queryParam("longitude", "25.5"))
                .andRespond(withSuccess(
                        "{\"timezone\":\"Europe/Sofia\"}", MediaType.APPLICATION_JSON));

        assertEquals("Europe/Sofia", client.forecast(41.9, 25.5).path("timezone").asText());
        server.verify();
    }

    @Test
    void failsExplicitlyWhenTheInternalTokenIsNotConfigured() {
        WeatherServiceClient client = new WeatherServiceClient(
                RestClient.builder(), "http://weather", "");

        assertThrows(IllegalStateException.class, () -> client.forecast(41.9, 25.5));
    }
}
