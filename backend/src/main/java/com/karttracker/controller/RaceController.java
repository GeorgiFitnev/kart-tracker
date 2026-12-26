package com.karttracker.controller;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.LiveTimingService;
import com.karttracker.service.TimingSourceDetector;
import com.karttracker.service.RaceSetupService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class RaceController {

    private final LiveTimingService liveTimingService;
    private final RaceSessionRepository sessionRepository;
    private final RaceSetupService raceSetupService;

    @GetMapping
    public List<RaceSession> listSessions() {
        return sessionRepository.findAllByOrderByCreatedAtDesc();
    }

    @GetMapping("/active")
    public ResponseEntity<RaceSession> getActiveSession() {
        return liveTimingService.getActiveSession()
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    public ResponseEntity<RaceSession> getSession(@PathVariable String id) {
        return sessionRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/start")
    public ResponseEntity<?> startSession(@RequestBody StartSessionRequest req) {
        try {
            TimingSourceDetector.detect(req.timingUrl());
            RaceSession session = liveTimingService.startSession(
                    req.kartNumber(),
                    req.sessionName(),
                    req.timingUrl()
            );
            if (req.raceDurationHours() != null) {
                raceSetupService.initialize(session.getId(), req.raceDurationHours());
            }
            return ResponseEntity.ok(session);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    @PostMapping("/{id}/finish")
    public ResponseEntity<Map<String, String>> finishSession(@PathVariable String id) {
        liveTimingService.finishSession(id);
        return ResponseEntity.ok(Map.of("status", "finished", "sessionId", id));
    }

    public record StartSessionRequest(
            String kartNumber,
            String sessionName,
            String timingSource,
            String timingUrl,
            Integer raceDurationHours
    ) {}
}
