package com.karttracker.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.service.WeatherServiceClient;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/weather")
@RequiredArgsConstructor
public class WeatherController {

    private final WeatherServiceClient weatherServiceClient;

    @GetMapping("/forecast")
    public ResponseEntity<?> forecast(
            @RequestParam double latitude,
            @RequestParam double longitude
    ) {
        try {
            return ResponseEntity.ok(weatherServiceClient.forecast(latitude, longitude));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        }
    }
}
