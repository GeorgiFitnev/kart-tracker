package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Service
public class WeatherServiceClient {

    private final RestClient restClient;
    private final String serviceToken;

    public WeatherServiceClient(
            RestClient.Builder builder,
            @Value("${karttracker.services.weather.url:http://localhost:8082}") String serviceUrl,
            @Value("${karttracker.services.weather.token:}") String serviceToken
    ) {
        restClient = builder.baseUrl(serviceUrl).build();
        this.serviceToken = serviceToken;
    }

    public JsonNode forecast(double latitude, double longitude) {
        if (serviceToken == null || serviceToken.isBlank()) {
            throw new IllegalStateException("WEATHER_INTERNAL_TOKEN is required for service-to-service calls");
        }
        try {
            JsonNode response = restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/internal/weather/forecast")
                            .queryParam("latitude", latitude)
                            .queryParam("longitude", longitude)
                            .build())
                    .header("X-Internal-Service-Token", serviceToken)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null) throw new IllegalStateException("Weather service returned no forecast");
            return response;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 400) {
                throw new IllegalArgumentException("Weather service rejected the coordinates", exception);
            }
            throw new IllegalStateException(
                    "Weather service request failed with HTTP " + exception.getStatusCode().value(),
                    exception);
        } catch (ResourceAccessException exception) {
            throw new IllegalStateException("Weather service is unavailable", exception);
        }
    }
}
