package com.karttracker.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.util.function.Supplier;

@Service
public class RaceSetupClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

    private final RestClient restClient;
    private final String serviceToken;
    private final ObjectMapper objectMapper;

    public RaceSetupClient(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            @Value("${karttracker.services.race-setup.url:http://localhost:8081}") String serviceUrl,
            @Value("${karttracker.services.race-setup.token:}") String serviceToken
    ) {
        this.restClient = restClientBuilder.baseUrl(serviceUrl).build();
        this.objectMapper = objectMapper;
        this.serviceToken = serviceToken;
    }

    public JsonNode getBlueprintDocument() {
        return invoke(() -> requireBody(restClient.get()
                .uri("/internal/race-setups/blueprints")
                .header(INTERNAL_TOKEN_HEADER, requireToken())
                .retrieve()
                .body(JsonNode.class), "Race blueprint service returned no document"));
    }

    public SetupResponse findSetup(String sessionId) {
        return invoke(() -> restClient.get()
                .uri("/internal/race-setups/{sessionId}", sessionId)
                .header(INTERNAL_TOKEN_HEADER, requireToken())
                .retrieve()
                .toEntity(SetupResponse.class)
                .getBody());
    }

    public SetupResponse getOrInitializeSetup(String sessionId) {
        return getOrInitializeSetup(sessionId, true);
    }

    public SetupResponse getOrInitializeSetup(String sessionId, boolean useBlueprint) {
        SetupResponse existing = findSetup(sessionId);
        if (existing != null && (useBlueprint || !"keb-2025".equals(existing.blueprintId()))) {
            return existing;
        }
        return initialize(sessionId, existing == null ? null : existing.durationHours(), useBlueprint);
    }

    public SetupResponse initialize(String sessionId, Integer durationHours) {
        return initialize(sessionId, durationHours, true);
    }

    public SetupResponse initialize(String sessionId, Integer durationHours, boolean useBlueprint) {
        return invoke(() -> requireBody(restClient.post()
                .uri("/internal/race-setups/{sessionId}/initialize", sessionId)
                .header(INTERNAL_TOKEN_HEADER, requireToken())
                .body(new InitializeRequest(durationHours, useBlueprint))
                .retrieve()
                .body(SetupResponse.class), "Race setup service returned no setup"));
    }

    public SetupResponse update(String sessionId, UpdateRequest request) {
        return invoke(() -> requireBody(restClient.put()
                .uri("/internal/race-setups/{sessionId}", sessionId)
                .header(INTERNAL_TOKEN_HEADER, requireToken())
                .body(request)
                .retrieve()
                .body(SetupResponse.class), "Race setup service returned no setup"));
    }

    public void delete(String sessionId) {
        invoke(() -> {
            restClient.delete()
                    .uri("/internal/race-setups/{sessionId}", sessionId)
                    .header(INTERNAL_TOKEN_HEADER, requireToken())
                    .retrieve()
                    .toBodilessEntity();
            return null;
        });
    }

    private String requireToken() {
        if (serviceToken == null || serviceToken.isBlank()) {
            throw new IllegalStateException("RACE_SETUP_INTERNAL_TOKEN is required for service-to-service calls");
        }
        return serviceToken;
    }

    private <T> T invoke(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 400) {
                throw invalidRequest(exception);
            }
            throw new IllegalStateException(
                    "Race setup service request failed with HTTP " + exception.getStatusCode().value(),
                    exception);
        } catch (ResourceAccessException exception) {
            throw new IllegalStateException("Race setup service is unavailable", exception);
        }
    }

    private IllegalArgumentException invalidRequest(RestClientResponseException exception) {
        try {
            JsonNode body = objectMapper.readTree(exception.getResponseBodyAsByteArray());
            String message = body.path("error").asText();
            if (message.isBlank()) {
                throw new IllegalStateException("Race setup service returned an invalid-request response without an error");
            }
            return new IllegalArgumentException(message, exception);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not parse race setup service validation error", e);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read race setup service validation error", e);
        }
    }

    private static <T> T requireBody(T value, String message) {
        if (value == null) throw new IllegalStateException(message);
        return value;
    }

    public record InitializeRequest(Integer durationHours, boolean useBlueprint) { }

    public record UpdateRequest(
            Integer durationHours,
            JsonNode categoryOverrides,
            String trackId,
            boolean useBlueprint
    ) { }

    public record SetupResponse(
            String sessionId,
            int durationHours,
            String blueprintId,
            String trackId,
            JsonNode blueprint,
            JsonNode tracks,
            JsonNode categoryOverrides
    ) { }
}
