package com.karttracker.controller;

import com.karttracker.dto.KartPerformanceDto;
import com.karttracker.dto.LaneQueueKartDto;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.PitStopRepository;
import com.karttracker.service.LaneQueueService;
import com.karttracker.service.LaneSettingsService;
import com.karttracker.service.LaneShareService;
import com.karttracker.service.PitStopService;
import com.karttracker.service.SseEmitterService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/lanes/shared")
@RequiredArgsConstructor
public class SharedLaneController {

    private final LaneShareService laneShareService;
    private final LaneQueueService laneQueueService;
    private final LaneSettingsService laneSettingsService;
    private final PitStopService pitStopService;
    private final PitStopRepository pitStopRepository;
    private final SseEmitterService sseEmitterService;

    @GetMapping("/state")
    public ResponseEntity<SharedLaneState> getState(@RequestHeader("X-Lane-Share-Token") String token) {
        return activeSession(token)
                .map(session -> ResponseEntity.ok()
                        .header("Cache-Control", "no-store")
                        .body(state(session)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/queue")
    public ResponseEntity<?> addKart(
            @RequestHeader("X-Lane-Share-Token") String token,
            @RequestBody LaneSettingsController.LaneKartRequest request) {
        RaceSession session = activeSession(token).orElse(null);
        if (session == null) return ResponseEntity.notFound().build();
        try {
            LaneQueueKartDto kart = laneQueueService.addKart(session.getId(), request.laneName());
            sseEmitterService.broadcastLaneUpdate(session.getId());
            return ResponseEntity.ok(kart);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/queue/{kartId}")
    public ResponseEntity<?> removeKart(
            @RequestHeader("X-Lane-Share-Token") String token,
            @PathVariable Long kartId) {
        RaceSession session = activeSession(token).orElse(null);
        if (session == null) return ResponseEntity.notFound().build();
        try {
            laneQueueService.removeAvailableKartFromSession(kartId, session.getId());
            sseEmitterService.broadcastLaneUpdate(session.getId());
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/stops/{pitStopId}")
    public ResponseEntity<?> assignLane(
            @RequestHeader("X-Lane-Share-Token") String token,
            @PathVariable Long pitStopId,
            @RequestBody LaneSettingsController.LaneAssignmentRequest request) {
        RaceSession session = activeSession(token).orElse(null);
        if (session == null) return ResponseEntity.notFound().build();
        try {
            String laneName = laneSettingsService.requireConfiguredLane(
                    request.laneName(), session.getOwnerId());
            if (pitStopRepository.findByIdAndSessionId(pitStopId, session.getId()).isEmpty()) {
                return ResponseEntity.notFound().build();
            }
            pitStopService.assignLane(session.getId(), pitStopId, laneName);
            return ResponseEntity.ok(Map.of("assigned", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping(value = "/stream", produces = "text/event-stream")
    public ResponseEntity<SseEmitter> stream(@RequestHeader("X-Lane-Share-Token") String token) {
        RaceSession session = activeSession(token).orElse(null);
        if (session == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache")
                .header("X-Accel-Buffering", "no")
                .body(sseEmitterService.createLaneEmitter(session.getId()));
    }

    private java.util.Optional<RaceSession> activeSession(String token) {
        return laneShareService.findActiveSession(token);
    }

    private SharedLaneState state(RaceSession session) {
        List<Map<String, Object>> stops = new ArrayList<>();
        for (PitStop stop : pitStopService.getAllPitStops(session.getId())) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", stop.getId());
            item.put("kartNumber", stop.getKartNumber());
            item.put("teamName", stop.getTeamName());
            item.put("exitTime", stop.getExitTime());
            item.put("exitLapNumber", stop.getExitLapNumber());
            item.put("laneName", stop.getLaneName());
            item.put("assignedLaneKartId", stop.getAssignedLaneKartId());
            item.put("assignedLaneKartTeamName", stop.getAssignedLaneKartTeamName());
            item.put("assignedLaneKartTransponderNumber", stop.getAssignedLaneKartTransponderNumber());
            item.put("assignedPhysicalKartNumber", stop.getAssignedPhysicalKartNumber());
            item.put("completedLaneKartId", stop.getCompletedLaneKartId());
            item.put("completedKartTeamName", stop.getCompletedKartTeamName());
            item.put("completedKartTransponderNumber", stop.getCompletedKartTransponderNumber());
            item.put("completedPhysicalKartNumber", stop.getCompletedPhysicalKartNumber());
            item.put("stintAvgLapMs", stop.getStintAvgLapMs());
            item.put("stintLapCount", stop.getStintLapCount());
            stops.add(item);
        }
        List<KartPerformanceDto> performance = pitStopService.getLatestKartPerformance(session.getId());
        return new SharedLaneState(
                session.getName(),
                laneSettingsService.getLaneNames(session.getOwnerId()),
                laneQueueService.getQueueKarts(session.getId()),
                stops,
                performance);
    }

    public record SharedLaneState(
            String sessionName,
            List<String> lanes,
            List<LaneQueueKartDto> laneKarts,
            List<Map<String, Object>> pitStops,
            List<KartPerformanceDto> kartPerformance) {}
}
