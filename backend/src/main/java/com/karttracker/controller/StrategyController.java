package com.karttracker.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.service.StrategyServiceClient;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/strategy")
@RequiredArgsConstructor
public class StrategyController {

    private final StrategyServiceClient strategyServiceClient;

    @PostMapping("/validate")
    public ResponseEntity<?> validate(@RequestBody JsonNode request) {
        try {
            return ResponseEntity.ok(strategyServiceClient.validate(request.path("plan")));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        }
    }

    @PostMapping("/generate")
    public ResponseEntity<?> generate(@RequestBody JsonNode request) {
        try {
            return ResponseEntity.ok(strategyServiceClient.generate(request));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        }
    }

    @PostMapping("/adjust-weather")
    public ResponseEntity<?> adjustWeather(@RequestBody JsonNode request) {
        try {
            return ResponseEntity.ok(strategyServiceClient.adjustWeather(request));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        }
    }
}
