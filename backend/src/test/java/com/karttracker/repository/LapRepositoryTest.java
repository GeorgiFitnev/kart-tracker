package com.karttracker.repository;

import com.karttracker.model.Lap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
class LapRepositoryTest {

    @Autowired
    private LapRepository lapRepository;

    @Test
    void stintQueryIncludesOnlyCleanLapsInsideItsLapRange() {
        lapRepository.saveAll(List.of(
                lap(5, false),
                lap(6, false),
                lap(7, false),
                lap(8, true),
                lap(11, false)
        ));

        List<Lap> stint = lapRepository.findStintLaps("session", "42", 5, 10);

        assertEquals(List.of(6, 7), stint.stream().map(Lap::getLapNumber).toList());
    }

    private Lap lap(int number, boolean pitLap) {
        return Lap.builder()
                .kartNumber("42")
                .lapNumber(number)
                .lapTimeMs(60_000L + number)
                .timestamp(Instant.parse("2026-01-01T10:00:00Z").plusSeconds(number))
                .source(Lap.TimingSource.MANUAL)
                .pitLap(pitLap)
                .sessionId("session")
                .build();
    }
}
