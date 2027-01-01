package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

@Service
public class StrategyServiceClient {

    private final RestClient restClient;
    private final String serviceToken;
    private final ObjectMapper objectMapper;

    public StrategyServiceClient(
            RestClient.Builder builder,
            ObjectMapper objectMapper,
            @Value("${karttracker.services.strategy.url:http://localhost:8083}") String serviceUrl,
            @Value("${karttracker.services.strategy.token:}") String serviceToken
    ) {
        restClient = builder.baseUrl(serviceUrl).build();
        this.objectMapper = objectMapper;
        this.serviceToken = serviceToken;
    }

    public JsonNode validate(JsonNode plan) {
        return post("/internal/strategy/validate", Map.of("plan", plan));
    }

    public JsonNode generate(JsonNode request) {
        return post("/internal/strategy/generate", request);
    }

    public JsonNode adjustWeather(JsonNode request) {
        return post("/internal/strategy/adjust-weather", request);
    }

    private JsonNode post(String path, Object body) {
        if (serviceToken == null || serviceToken.isBlank()) {
            throw new IllegalStateException("STRATEGY_INTERNAL_TOKEN is required for service-to-service calls");
        }
        try {
            JsonNode response = restClient.post()
                    .uri(path)
                    .header("X-Internal-Service-Token", serviceToken)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null) throw new IllegalStateException("Strategy service returned no result");
            return response;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 400) {
                throw invalidRequest(exception);
            }
            throw new IllegalStateException(
                    "Strategy service request failed with HTTP " + exception.getStatusCode().value(),
                    exception);
        } catch (ResourceAccessException exception) {
            throw new IllegalStateException("Strategy service is unavailable", exception);
        }
    }

    private IllegalArgumentException invalidRequest(RestClientResponseException exception) {
        try {
            String message = objectMapper.readTree(exception.getResponseBodyAsByteArray())
                    .path("error").asText();
            if (message.isBlank()) {
                throw new IllegalStateException("Strategy service returned a validation error without a message");
            }
            return new IllegalArgumentException(message, exception);
        } catch (java.io.IOException parseException) {
            throw new IllegalStateException("Could not parse strategy service validation error", parseException);
        }
    }
}
