package com.karttracker.weather.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.weather.service.WeatherForecastService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/internal")
public class InternalWeatherController {

    private final WeatherForecastService weatherForecastService;

    public InternalWeatherController(WeatherForecastService weatherForecastService) {
        this.weatherForecastService = weatherForecastService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @GetMapping("/weather/forecast")
    public JsonNode forecast(
            @RequestParam double latitude,
            @RequestParam double longitude
    ) {
        try {
            return weatherForecastService.forecast(latitude, longitude);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        } catch (WeatherForecastService.WeatherProviderException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, exception.getMessage(), exception);
        }
    }
}
