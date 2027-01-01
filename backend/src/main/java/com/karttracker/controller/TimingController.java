package com.karttracker.controller;

import com.karttracker.model.Lap;
import com.karttracker.model.TimingMessage;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.config.AuthFilter;
import com.karttracker.service.LapComparisonService;
import com.karttracker.service.LiveTimingService;
import com.karttracker.service.PitStopService;
import com.karttracker.service.PitLapDetectionService;
import com.karttracker.service.SseEmitterService;
import com.karttracker.service.TimingMessageService;
import com.karttracker.service.FieldStateService;
import com.karttracker.repository.AccountRepository;
import com.karttracker.model.Account;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/timing")
@RequiredArgsConstructor
public class TimingController {

    private final LapRepository lapRepository;
    private final SseEmitterService sseEmitterService;
    private final LiveTimingService liveTimingService;
    private final LapComparisonService lapComparisonService;
    private final PitStopService pitStopService;
    private final PitLapDetectionService pitLapDetectionService;
    private final RaceSessionRepository raceSessionRepository;
    private final AccountRepository accountRepository;
    private final TimingMessageService timingMessageService;
    private final FieldStateService fieldStateService;

    /**
     * SSE stream: GET /api/timing/{sessionId}/stream
     * Frontend subscribes here to receive real-time lap events.
     */
    @GetMapping(value = "/{sessionId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> streamLaps(
            @PathVariable String sessionId,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(sseEmitterService.createEmitter(sessionId));
    }

    /** GET /api/timing/{sessionId}/laps?kartNumber=42 */
    @GetMapping("/{sessionId}/laps")
    public ResponseEntity<List<Lap>> getLaps(
            @PathVariable String sessionId,
            @RequestParam(required = false) String kartNumber,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) {
            return ResponseEntity.notFound().build();
        }

        if (kartNumber != null) {
            if (!kartNumber.isBlank()) {
                pitLapDetectionService.detectPitLaps(sessionId, kartNumber);
            }
            return ResponseEntity.ok(lapRepository.findBySessionIdAndKartNumberOrderByLapNumberAsc(sessionId, kartNumber));
        }
        return ResponseEntity.ok(lapRepository.findBySessionIdOrderByLapNumberAsc(sessionId));
    }

    @GetMapping("/{sessionId}/messages")
    public ResponseEntity<List<TimingMessage>> getTimingMessages(
            @PathVariable String sessionId,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(timingMessageService.getMessages(sessionId));
    }

    @GetMapping("/{sessionId}/field")
    public ResponseEntity<?> getFieldState(
            @PathVariable String sessionId,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(fieldStateService.getField(sessionId));
    }

    @PostMapping("/{sessionId}/messages/{messageId}/dismiss")
    public ResponseEntity<TimingMessage> dismissTimingMessage(
            @PathVariable String sessionId,
            @PathVariable String messageId,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok(timingMessageService.dismiss(sessionId, messageId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/{sessionId}/comparison")
    public ResponseEntity<?> getLapComparison(
            @PathVariable String sessionId,
            @RequestParam(defaultValue = "3") int top,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok(lapComparisonService.compare(sessionId, top));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/{sessionId}/laps/{lapId}/pit")
    public ResponseEntity<?> setLapPitFlag(
            @PathVariable String sessionId,
            @PathVariable Long lapId,
            @RequestBody PitLapRequest request,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        if (!canReadSession(sessionId, accountId)) {
            return ResponseEntity.notFound().build();
        }
        Optional<Lap> lapResult = lapRepository.findById(lapId);
        if (lapResult.isEmpty() || !sessionId.equals(lapResult.get().getSessionId())) {
            return ResponseEntity.notFound().build();
        }

        Lap lap = lapResult.get();
        boolean flagChanged = lap.isPitLap() != request.pitLap();
        boolean sourceChanged = !lap.isPitLapManuallySet() || lap.isPitLapAutoDetected();
        if (!flagChanged && !sourceChanged) {
            return ResponseEntity.ok(lap);
        }

        lap.setPitLap(request.pitLap());
        lap.setPitLapAutoDetected(false);
        lap.setPitLapManuallySet(true);
        lap.setPitLapSource(Lap.PitLapSource.MANUAL);
        Lap saved = lapRepository.save(lap);
        sseEmitterService.broadcastLap(sessionId, saved);
        return ResponseEntity.ok(saved);
    }

    /**
     * POST /api/timing/manual-lap
     * Add a manual lap (for testing without a live timing feed, or fallback entry).
     */
    @PostMapping("/manual-lap")
    public ResponseEntity<?> addManualLap(
            @RequestBody ManualLapRequest req,
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        var activeSession = liveTimingService.getActiveSession(accountId);
        if (activeSession.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "No active session"));
        }

        var session = activeSession.get();
        int nextLap = lapRepository.findMaxLapNumber(session.getId(), session.getKartNumber())
                .orElse(0) + 1;
        int lapNumber = req.lapNumber() != null ? req.lapNumber() : nextLap;

        Lap lap = Lap.builder()
                .sessionId(session.getId())
                .kartNumber(session.getKartNumber())
                .lapNumber(lapNumber)
                .lapTimeMs(req.lapTimeMs())
                .timestamp(Instant.now())
                .source(Lap.TimingSource.MANUAL)
                .pitLap((req.pitLap() != null && req.pitLap())
                        || pitStopService.isPitLap(session.getId(), session.getKartNumber(), lapNumber))
                .pitLapManuallySet(req.pitLap() != null)
                .build();

        Lap saved = lapRepository.save(lap);
        sseEmitterService.broadcastLap(session.getId(), saved);
        return ResponseEntity.ok(saved);
    }

    /** GET /api/timing/status — connection status of timing sources */
    @GetMapping("/status")
    public Map<String, Object> getTimingStatus(
            @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        var active = liveTimingService.getActiveSession(accountId);
        Map<String, Object> status = new HashMap<>();
        status.put("activeSession", active.isPresent());
        status.put("sessionId", active.map(s -> s.getId()).orElse(null));
        status.put("kartNumber", active.map(s -> s.getKartNumber()).orElse(null));
        status.put("timingSource", active.map(s -> s.getTimingSource().name()).orElse(null));
        return status;
    }

    /**
     * POST /api/timing/replay?source=APEX_TIMING&file=apex_timing-20261205-130000.jsonl&speed=10
     * Replays a recording made with karttracker.timing.record-frames=true. Needs an active session.
     */
    @PostMapping("/replay")
    public ResponseEntity<?> replay(@RequestParam String source,
                                    @RequestParam String file,
    @RequestParam(defaultValue = "10") double speed,
    @RequestAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE) String accountId) {
        try {
            liveTimingService.replay(accountId, Lap.TimingSource.valueOf(source.toUpperCase()), file, speed);
            return ResponseEntity.ok(Map.of("status", "replaying", "file", file, "speed", speed));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    public record ManualLapRequest(
            Integer lapNumber,
            Long lapTimeMs,
            Boolean pitLap
    ) {}

    public record PitLapRequest(boolean pitLap) {}

    private boolean canReadSession(String sessionId, String accountId) {
        boolean admin = accountRepository != null
                && accountRepository.findById(accountId)
                        .map(Account::getRole)
                        .map(role -> role == Account.Role.ADMIN)
                        .orElse(false);
        return admin
                ? raceSessionRepository.findById(sessionId).isPresent()
                : raceSessionRepository.findByIdAndOwnerId(sessionId, accountId).isPresent();
    }
}
