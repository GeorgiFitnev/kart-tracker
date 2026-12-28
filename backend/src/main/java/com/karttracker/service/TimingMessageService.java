package com.karttracker.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.karttracker.model.RaceSession;
import com.karttracker.model.RaceSetup;
import com.karttracker.model.TimingMessage;
import com.karttracker.repository.RaceSessionRepository;
import com.karttracker.repository.RaceSetupRepository;
import com.karttracker.repository.TimingMessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class TimingMessageService {

    private static final Pattern PENALTY_WORD = Pattern.compile(
            "(?i)\\b(?:penalt\\p{L}*|penaliz\\p{L}*|sanci[oó]n|sanction\\p{L}*)\\b");
    private static final Pattern LAP_PENALTY = Pattern.compile(
            "(?i)(\\d+)\\s*(?:laps?|vueltas?|tours?|giri|runde[n]?)\\b");
    private static final Pattern TIME_PENALTY = Pattern.compile(
            "(?i)(?:pit\\s*time|time\\s*pit|tiempo\\s*(?:de\\s*)?pit|"
                    + "temps?\\s*(?:de\\s*)?pit|tempo\\s*(?:di\\s*)?pit|"
                    + "pit\\s*penalt\\p{L}*|time\\s*penalt\\p{L}*)"
                    + "[^\\d]{0,30}(\\d{1,2}):(\\d{2})");
    private static final Pattern START_MESSAGE = Pattern.compile(
            "(?i)^(?:race\\s+)?start(?:\\s+of\\s+race)?$");
    private static final DateTimeFormatter PROVIDER_TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm[:ss]");

    private final TimingMessageRepository messageRepository;
    private final RaceSessionRepository sessionRepository;
    private final RaceSetupRepository raceSetupRepository;
    private final RaceBlueprintService raceBlueprintService;
    private final SseEmitterService sseEmitterService;

    @Transactional(readOnly = true)
    public List<TimingMessage> getMessages(String sessionId) {
        return messageRepository.findBySessionIdOrderByCreatedAtDesc(sessionId);
    }

    @Transactional
    public void ingest(String sessionId, String selectedKartNumber,
                       List<ApexFrameParser.TimingComment> comments) {
        for (ApexFrameParser.TimingComment comment : comments) {
            boolean hasPenaltyDetails = LAP_PENALTY.matcher(comment.text()).find()
                    || TIME_PENALTY.matcher(comment.text()).find();
            boolean penalty = PENALTY_WORD.matcher(comment.text()).find()
                    || ("red".equalsIgnoreCase(comment.flag()) && hasPenaltyDetails);
            if (penalty && !comment.kartNumber().isBlank()
                    && !comment.kartNumber().equals(selectedKartNumber)) {
                continue;
            }

            if (isOfficialStart(comment)) {
                recordOfficialStart(sessionId, comment.time());
            }

            String id = messageId(sessionId, comment);
            if (messageRepository.existsById(id)) continue;

            int lapPenalty = 0;
            int timePenaltySeconds = 0;
            if (penalty) {
                Matcher lapMatch = LAP_PENALTY.matcher(comment.text());
                if (lapMatch.find()) lapPenalty = Integer.parseInt(lapMatch.group(1));
                Matcher timeMatch = TIME_PENALTY.matcher(comment.text());
                if (timeMatch.find()) {
                    timePenaltySeconds = Integer.parseInt(timeMatch.group(1)) * 60
                            + Integer.parseInt(timeMatch.group(2));
                }
            }
            TimingMessage message = TimingMessage.builder()
                    .id(id)
                    .sessionId(sessionId)
                    .providerTime(comment.time())
                    .flag(comment.flag())
                    .kartNumber(comment.kartNumber())
                    .text(comment.text())
                    .type(penalty ? TimingMessage.MessageType.PENALTY : TimingMessage.MessageType.INFO)
                    .lapPenaltyCount(lapPenalty)
                    .timePenaltySeconds(timePenaltySeconds)
                    .dismissed(false)
                    .timePenaltyServed(false)
                    .createdAt(Instant.now())
                    .build();
            TimingMessage saved = messageRepository.save(message);
            sseEmitterService.broadcastTimingMessage(sessionId, saved);
        }
    }

    @Transactional
    public TimingMessage dismiss(String sessionId, String messageId) {
        TimingMessage message = messageRepository.findById(messageId)
                .filter(candidate -> candidate.getSessionId().equals(sessionId))
                .orElseThrow(() -> new IllegalArgumentException("Timing message was not found"));
        if (!message.isDismissed()) {
            message.setDismissed(true);
            message = messageRepository.save(message);
            sseEmitterService.broadcastTimingMessage(sessionId, message);
        }
        return message;
    }

    @Transactional
    public void markTimePenaltiesServedIfMet(String sessionId, Long boxDurationMs) {
        List<TimingMessage> pending = messageRepository.findBySessionIdOrderByCreatedAtDesc(sessionId)
                .stream()
                .filter(message -> message.getType() == TimingMessage.MessageType.PENALTY)
                .filter(message -> message.getTimePenaltySeconds() > 0 && !message.isTimePenaltyServed())
                .toList();
        int pendingPenaltySeconds = pending.stream()
                .mapToInt(TimingMessage::getTimePenaltySeconds)
                .sum();
        if (pendingPenaltySeconds == 0 || boxDurationMs == null) return;

        long minimumMs = (long) (minimumPitSeconds(sessionId) + pendingPenaltySeconds) * 1000;
        if (boxDurationMs < minimumMs) return;

        for (TimingMessage message : pending) {
            message.setTimePenaltyServed(true);
            TimingMessage saved = messageRepository.save(message);
            sseEmitterService.broadcastTimingMessage(sessionId, saved);
        }
    }

    private int minimumPitSeconds(String sessionId) {
        Optional<RaceSetup> setup = raceSetupRepository.findById(sessionId);
        String trackId = setup.map(RaceSetup::getTrackId).orElse(null);
        if (trackId == null || trackId.isBlank()) return 135;
        for (JsonNode track : raceBlueprintService.getDocument().path("tracks")) {
            if (trackId.equals(track.path("id").asText())) {
                return track.path("minPitSeconds").asInt(135);
            }
        }
        return 135;
    }

    private boolean isOfficialStart(ApexFrameParser.TimingComment comment) {
        String text = comment.text().toLowerCase(Locale.ROOT);
        return !comment.time().isBlank()
                && (START_MESSAGE.matcher(text).matches() || "inicio".equals(text)
                || "salida".equals(text) || "inicio de carrera".equals(text)
                || "départ".equals(text) || "partenza".equals(text));
    }

    private void recordOfficialStart(String sessionId, String providerTime) {
        LocalTime startTime;
        try {
            startTime = LocalTime.parse(providerTime, PROVIDER_TIME_FORMAT);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid official race start time: " + providerTime, e);
        }
        sessionRepository.findById(sessionId).ifPresent(session -> {
            if (session.getOfficialStartTime() == null) {
                session.setOfficialStartTime(startTime);
                sessionRepository.save(session);
                sseEmitterService.broadcastOfficialRaceStart(sessionId, startTime);
            }
        });
    }

    private String messageId(String sessionId, ApexFrameParser.TimingComment comment) {
        String identity = sessionId + "\u001f" + comment.time() + "\u001f" + comment.flag()
                + "\u001f" + comment.kartNumber() + "\u001f" + comment.text();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
