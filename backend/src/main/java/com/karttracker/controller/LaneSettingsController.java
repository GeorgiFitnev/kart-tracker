package com.karttracker.controller;

import com.karttracker.service.LaneSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/lanes")
@RequiredArgsConstructor
public class LaneSettingsController {

    private final LaneSettingsService laneSettingsService;

    @GetMapping
    public List<String> getLaneNames() {
        return laneSettingsService.getLaneNames();
    }

    @PutMapping
    public ResponseEntity<?> replaceLaneNames(@RequestBody LaneSettingsRequest request) {
        try {
            return ResponseEntity.ok(laneSettingsService.replaceLaneNames(request.lanes()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    public record LaneSettingsRequest(List<String> lanes) {}
}
