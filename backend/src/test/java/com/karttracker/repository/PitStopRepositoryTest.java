package com.karttracker.repository;

import com.karttracker.model.Lap;
import com.karttracker.model.PitStop;
import com.karttracker.model.RaceSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
class PitStopRepositoryTest {

    @Autowired
    private PitStopRepository pitStopRepository;

    @Autowired
    private RaceSessionRepository raceSessionRepository;

    @Test
    void returnsPitStopsWithMostRecentSessionsFirst() {
        raceSessionRepository.saveAll(List.of(
                session("older", Instant.parse("2026-01-01T10:00:00Z")),
                session("newer", Instant.parse("2026-01-02T10:00:00Z"))
        ));
        pitStopRepository.saveAll(List.of(
                pitStop("older", "42", Instant.parse("2026-01-01T11:00:00Z")),
                pitStop("newer", "42", Instant.parse("2026-01-02T11:00:00Z"))
        ));

        List<PitStop> result = pitStopRepository.findAllBySessionCreatedAtDescending();

        assertEquals(List.of("newer", "older"), result.stream().map(PitStop::getSessionId).toList());
    }

    private static RaceSession session(String id, Instant createdAt) {
        return RaceSession.builder()
                .id(id)
                .name(id)
                .kartNumber("42")
                .status(RaceSession.SessionStatus.FINISHED)
                .timingSource(Lap.TimingSource.APEX_TIMING)
                .createdAt(createdAt)
                .build();
    }

    private static PitStop pitStop(String sessionId, String kartNumber, Instant entryTime) {
        return PitStop.builder()
                .sessionId(sessionId)
                .kartNumber(kartNumber)
                .entryLapNumber(10)
                .entryTime(entryTime)
                .build();
    }
}
