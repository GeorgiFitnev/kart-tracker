package com.karttracker.controller;

import com.karttracker.model.Lap;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.service.LiveTimingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class RaceController {

    private final LiveTimingService liveTimingService;
    private final RaceSessionRepository sessionRepository;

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
        if (req == null || req.kartNumber() == null || req.kartNumber().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Team number is required."));
        }

        Lap.TimingSource source;
        try {
            source = Lap.TimingSource.valueOf(req.timingSource().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Select a supported timing source."));
        }
        if (req.liveTimingUrl() != null && !isApexTimingUrl(req.liveTimingUrl())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Enter a secure ApexTiming live-timing URL."));
        }
        if (!isValidLocation(req)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Select a valid city location."));
        }

        RaceSession session = liveTimingService.startSession(
                req.kartNumber(),
                req.sessionName(),
                source,
                req.liveTimingUrl(),
                req.city(),
                req.latitude(),
                req.longitude(),
                req.timeZone()
        );
        return ResponseEntity.ok(session);
    }

    private boolean isApexTimingUrl(String value) {
        try {
            if (value.length() > 2048) return false;
            URI uri = URI.create(value);
            String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getUserInfo() == null
                    && host != null
                    && (host.equalsIgnoreCase("apex-timing.com")
                    || host.toLowerCase(Locale.ROOT).endsWith(".apex-timing.com"));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean isValidLocation(StartSessionRequest request) {
        boolean noLocationProvided = request.city() == null
                && request.latitude() == null
                && request.longitude() == null
                && request.timeZone() == null;
        if (noLocationProvided) return true;
        if (request.city() == null || request.city().isBlank()
                || request.latitude() == null || request.longitude() == null
                || request.timeZone() == null || request.timeZone().isBlank()
                || !Double.isFinite(request.latitude()) || !Double.isFinite(request.longitude())
                || request.latitude() < -90 || request.latitude() > 90
                || request.longitude() < -180 || request.longitude() > 180) {
            return false;
        }

        try {
            ZoneId.of(request.timeZone());
            return true;
        } catch (DateTimeException e) {
            return false;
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
            String liveTimingUrl,
            String city,
            Double latitude,
            Double longitude,
            String timeZone
    ) {}
}
