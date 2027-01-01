package com.karttracker.weather.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class WeatherForecastService {

    private final RestClient restClient;

    public WeatherForecastService(
            RestClient.Builder builder,
            @Value("${karttracker.weather.provider-url:https://api.open-meteo.com/v1}") String providerUrl
    ) {
        restClient = builder.baseUrl(providerUrl).build();
    }

    public JsonNode forecast(double latitude, double longitude) {
        validateCoordinates(latitude, longitude);
        try {
            JsonNode response = restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/forecast")
                            .queryParam("latitude", latitude)
                            .queryParam("longitude", longitude)
                            .queryParam("hourly", "precipitation_probability,precipitation,rain,weather_code")
                            .queryParam("forecast_days", 16)
                            .queryParam("timezone", "auto")
                            .queryParam("timeformat", "unixtime")
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null || !response.path("hourly").path("time").isArray()) {
                throw new IllegalStateException("Weather provider returned no hourly forecast data");
            }
            return response;
        } catch (RestClientException exception) {
            throw new WeatherProviderException("Weather provider request failed", exception);
        }
    }

    private static void validateCoordinates(double latitude, double longitude) {
        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90");
        }
        if (!Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180");
        }
    }

    public static class WeatherProviderException extends RuntimeException {
        public WeatherProviderException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
