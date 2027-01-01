package com.karttracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import com.karttracker.repository.LapRepository;
import com.karttracker.repository.RaceSessionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TimingWebSocketClientTest {

    @Test
    void historicalReplayCorrectsAnExistingApexLapAndBroadcastsTheUpdate() {
        LapRepository laps = mock(LapRepository.class);
        RaceSessionRepository sessions = mock(RaceSessionRepository.class);
        SseEmitterService sse = mock(SseEmitterService.class);
        TestClient client = client(laps, sessions, sse);
        Lap existing = existingLap(Lap.TimingSource.APEX_TIMING);
        when(laps.findBySessionIdAndKartNumberAndLapNumber("session", "51", 1))
                .thenReturn(Optional.of(existing));
        when(laps.save(existing)).thenReturn(existing);
        client.laps = List.of(incomingLap());

        client.replayHistory();

        assertEquals(61_000L, existing.getLapTimeMs());
        assertEquals("no16", existing.getCategoryColor());
        verify(laps).save(existing);
        verify(sse).broadcastLap("session", existing);
    }

    @Test
    void historicalReplayDoesNotReplaceManualLaps() {
        LapRepository laps = mock(LapRepository.class);
        RaceSessionRepository sessions = mock(RaceSessionRepository.class);
        SseEmitterService sse = mock(SseEmitterService.class);
        TestClient client = client(laps, sessions, sse);
        Lap existing = existingLap(Lap.TimingSource.MANUAL);
        when(laps.findBySessionIdAndKartNumberAndLapNumber("session", "51", 1))
                .thenReturn(Optional.of(existing));
        client.laps = List.of(incomingLap());

        client.replayHistory();

        assertEquals(75_000L, existing.getLapTimeMs());
        verify(laps, never()).save(any(Lap.class));
        verify(sse, never()).broadcastLap("session", existing);
    }

    @Test
    void importedHistoricalLapsArePersistedAndBroadcastForTheirSession() {
        LapRepository laps = mock(LapRepository.class);
        RaceSessionRepository sessions = mock(RaceSessionRepository.class);
        SseEmitterService sse = mock(SseEmitterService.class);
        TestClient client = client(laps, sessions, sse);
        when(laps.findBySessionIdAndKartNumberAndLapNumber("session", "51", 1))
                .thenReturn(Optional.empty());
        when(laps.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));

        client.importLaps("session", List.of(incomingLap()));

        verify(laps).save(any(Lap.class));
        verify(sse).broadcastLap(eq("session"), any(Lap.class));
    }

    @Test
    void historicalOutLapIsMarkedForExclusion() {
        LapRepository laps = mock(LapRepository.class);
        RaceSessionRepository sessions = mock(RaceSessionRepository.class);
        SseEmitterService sse = mock(SseEmitterService.class);
        PitStopService pitStops = mock(PitStopService.class);
        TestClient client = client(laps, sessions, sse);
        ReflectionTestUtils.setField(client, "pitStopService", pitStops);
        when(pitStops.isPitLap("session", "51", 1)).thenReturn(true);
        when(laps.findBySessionIdAndKartNumberAndLapNumber("session", "51", 1))
                .thenReturn(Optional.empty());
        when(laps.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));
        client.laps = List.of(incomingLap());

        client.importLaps("session", client.laps);

        verify(laps).save(org.mockito.ArgumentMatchers.argThat(Lap::isPitLap));
        assertTrue(client.laps.get(0).isPitLap());
    }

    @Test
    void liveCompetitorLapsAreBroadcastWithoutCategoryMetadata() {
        LapRepository laps = mock(LapRepository.class);
        RaceSessionRepository sessions = mock(RaceSessionRepository.class);
        SseEmitterService sse = mock(SseEmitterService.class);
        TestClient client = client(laps, sessions, sse);
        Lap competitorLap = incomingLap();
        competitorLap.setKartNumber("52");
        competitorLap.setCategoryColor(null);
        when(laps.findBySessionIdAndKartNumberAndLapNumber("session", "52", 1))
                .thenReturn(Optional.empty());
        when(laps.save(any(Lap.class))).thenAnswer(invocation -> invocation.getArgument(0));
        client.laps = List.of(competitorLap);

        client.emitPitSignals();

        verify(sse).broadcastCompetitorLap(eq("session"), any(Lap.class));
    }

    @Test
    void liveTimingPitSignalsAreRecordedForCompetitorKarts() {
        LapRepository laps = mock(LapRepository.class);
        RaceSessionRepository sessions = mock(RaceSessionRepository.class);
        SseEmitterService sse = mock(SseEmitterService.class);
        PitStopService pitStops = mock(PitStopService.class);
        TestClient client = client(laps, sessions, sse);
        ReflectionTestUtils.setField(client, "pitStopService", pitStops);
        PitStop openStop = PitStop.builder()
                .id(3L)
                .sessionId("session")
                .kartNumber("52")
                .build();
        when(pitStops.getOpenPitStop("session", "52"))
                .thenReturn(Optional.empty(), Optional.of(openStop));
        client.pitSignals = List.of(new TimingWebSocketClient.PitSignal("52", true));

        client.emitPitSignals();
        client.pitSignals = List.of(new TimingWebSocketClient.PitSignal("52", false));
        client.emitPitSignals();

        verify(pitStops).enterBox(
                any(RaceSession.class), eq("52"), eq((String) null), eq("Detected from live timing"));
        verify(pitStops).exitBox(any(RaceSession.class), eq("52"), eq(null));
    }

    @Test
    void historicalPitSignalsAreNotRecordedWithCurrentTimestamps() {
        LapRepository laps = mock(LapRepository.class);
        RaceSessionRepository sessions = mock(RaceSessionRepository.class);
        SseEmitterService sse = mock(SseEmitterService.class);
        PitStopService pitStops = mock(PitStopService.class);
        TestClient client = client(laps, sessions, sse);
        ReflectionTestUtils.setField(client, "pitStopService", pitStops);
        client.pitSignals = List.of(new TimingWebSocketClient.PitSignal("52", true));

        client.replayHistory();

        verify(pitStops, never()).getOpenPitStop("session", "52");
    }

    @Test
    void persistsAndBroadcastsTheSelectedKartsCumulativePitCount() {
        LapRepository laps = mock(LapRepository.class);
        RaceSessionRepository sessions = mock(RaceSessionRepository.class);
        SseEmitterService sse = mock(SseEmitterService.class);
        TestClient client = client(laps, sessions, sse);
        client.pitCounts = List.of(new TimingWebSocketClient.PitCountSignal("51", 4));

        client.emitPitCounts();

        verify(sessions).save(argThat(session -> session.getReportedPitStopCount() == 4));
        verify(sse).broadcastPitCount("session", "51", 4);
    }

    private static TestClient client(
            LapRepository laps, RaceSessionRepository sessions, SseEmitterService sse) {
        TestClient client = new TestClient();
        ReflectionTestUtils.setField(client, "lapRepository", laps);
        ReflectionTestUtils.setField(client, "sessionRepository", sessions);
        ReflectionTestUtils.setField(client, "sseEmitterService", sse);
        ReflectionTestUtils.setField(client, "pitStopService", mock(PitStopService.class));
        ReflectionTestUtils.setField(client, "pitLapDetectionService", mock(PitLapDetectionService.class));
        ReflectionTestUtils.setField(client, "objectMapper", new ObjectMapper());
        when(sessions.findById("session")).thenReturn(Optional.of(RaceSession.builder()
                .id("session")
                .kartNumber("51")
                .status(RaceSession.SessionStatus.ACTIVE)
                .build()));
        when(sessions.save(any(RaceSession.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        client.setSessionId("session");
        return client;
    }

    private static Lap existingLap(Lap.TimingSource source) {
        return Lap.builder()
                .id(1L)
                .sessionId("session")
                .kartNumber("51")
                .lapNumber(1)
                .lapTimeMs(75_000L)
                .timestamp(Instant.EPOCH)
                .source(source)
                .categoryColor("no8")
                .build();
    }

    private static Lap incomingLap() {
        return Lap.builder()
                .kartNumber("51")
                .lapNumber(1)
                .lapTimeMs(61_000L)
                .categoryColor("no16")
                .build();
    }

    private static final class TestClient extends TimingWebSocketClient {
        private List<Lap> laps = List.of();
        private List<PitSignal> pitSignals = List.of();
        private List<PitCountSignal> pitCounts = List.of();

        @Override
        protected Lap.TimingSource getSource() {
            return Lap.TimingSource.APEX_TIMING;
        }

        @Override
        protected String getDefaultWsUrl() {
            return null;
        }

        @Override
        protected FeedResult parseMessage(String message) {
            return new FeedResult(laps, pitSignals, pitCounts);
        }

        private void replayHistory() {
            processHistoricalFrame("history");
        }

        private void importLaps(String sessionId, List<Lap> laps) {
            processHistoricalLaps(sessionId, laps);
        }

        private void emitPitSignals() {
            processFrame("live");
        }

        private void emitPitCounts() {
            processFrame("pit-count");
        }
    }
}
