package com.karttracker.controller;

import com.karttracker.dto.LapWindowDto;
import com.karttracker.dto.KartPerformanceDto;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import com.karttracker.service.LiveTimingService;
import com.karttracker.service.PitStopService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/pit")
@RequiredArgsConstructor
public class PitStopController {

    private final PitStopService pitStopService;
    private final LiveTimingService liveTimingService;

    /** POST /api/pit/enter  — pit crew presses "ENTER BOX" */
    @PostMapping("/enter")
    public ResponseEntity<?> enterBox(@RequestBody PitActionRequest req) {
        RaceSession session = resolveSession(req.sessionId());
        if (session == null) return ResponseEntity.badRequest()
                .body(Map.of("error", "No active session found"));

        try {
            PitStop pitStop = pitStopService.enterBox(session, req.notes());
            return ResponseEntity.ok(pitStop);
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** POST /api/pit/exit  — pit crew presses "EXIT BOX" */
    @PostMapping("/exit")
    public ResponseEntity<?> exitBox(@RequestBody PitActionRequest req) {
        RaceSession session = resolveSession(req.sessionId());
        if (session == null) return ResponseEntity.badRequest()
                .body(Map.of("error", "No active session found"));

        try {
            LapWindowDto window = pitStopService.exitBox(session, req.notes());
            return ResponseEntity.ok(window);
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/{sessionId}/stops/{pitStopId}/lane")
    public ResponseEntity<?> assignLane(
            @PathVariable String sessionId,
            @PathVariable Long pitStopId,
            @RequestBody LaneAssignmentRequest request) {
        RaceSession session = resolveSession(sessionId);
        if (session == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "No active session found"));
        }
        try {
            return ResponseEntity.ok(pitStopService.assignLane(sessionId, pitStopId, request.laneName()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** GET /api/pit/{sessionId}/stops — all karts; optionally filter with kartNumber */
    @GetMapping("/{sessionId}/stops")
    public List<PitStop> getPitStops(
            @PathVariable String sessionId,
            @RequestParam(required = false) String kartNumber) {
        return kartNumber == null || kartNumber.isBlank()
                ? pitStopService.getAllPitStops(sessionId)
                : pitStopService.getPitStops(sessionId, kartNumber);
    }

    @GetMapping("/performance/latest")
    public List<KartPerformanceDto> getLatestKartPerformance() {
        RaceSession active = liveTimingService.getActiveSession().orElse(null);
        return active == null
                ? List.of()
                : pitStopService.getLatestKartPerformance(active.getId());
    }

    /** GET /api/pit/{sessionId}/windows?kartNumber=42 — all analysis windows */
    @GetMapping("/{sessionId}/windows")
    public List<LapWindowDto> getWindows(
            @PathVariable String sessionId,
            @RequestParam String kartNumber) {
        return pitStopService.getAllWindows(sessionId, kartNumber);
    }

    /** GET /api/pit/open?sessionId=...&kartNumber=42 — is kart currently in box? */
    @GetMapping("/open")
    public ResponseEntity<PitStop> getOpenStop(
            @RequestParam String sessionId,
            @RequestParam String kartNumber) {
        return pitStopService.getOpenPitStop(sessionId, kartNumber)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private RaceSession resolveSession(String sessionId) {
        if (sessionId != null && !sessionId.isBlank()) {
            // Try to find by explicit ID
            return liveTimingService.getActiveSession()
                    .filter(s -> s.getId().equals(sessionId))
                    .orElse(null);
        }
        return liveTimingService.getActiveSession().orElse(null);
    }

    public record PitActionRequest(
            String sessionId,
            String notes
    ) {}

    public record LaneAssignmentRequest(String laneName) {}
}
