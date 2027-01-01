package com.karttracker.weather.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherForecastServiceTest {

    @Test
    void fetchesTheHourlyForecastForTheRequestedCoordinates() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WeatherForecastService service = new WeatherForecastService(builder, "https://weather.test/v1");
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://weather.test/v1/forecast?")))
                .andExpect(queryParam("latitude", "41.9"))
                .andExpect(queryParam("longitude", "25.5"))
                .andExpect(queryParam("forecast_days", "16"))
                .andRespond(withSuccess(
                        "{\"timezone\":\"Europe/Sofia\",\"hourly\":{\"time\":[1]}}",
                        org.springframework.http.MediaType.APPLICATION_JSON));

        assertEquals("Europe/Sofia", service.forecast(41.9, 25.5).path("timezone").asText());
        server.verify();
    }

    @Test
    void rejectsInvalidCoordinatesBeforeCallingTheProvider() {
        WeatherForecastService service = new WeatherForecastService(
                RestClient.builder(), "https://weather.test/v1");

        assertThrows(IllegalArgumentException.class, () -> service.forecast(91, 25));
        assertThrows(IllegalArgumentException.class, () -> service.forecast(41, -181));
    }
}
