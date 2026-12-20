package com.karttracker.repository;

import com.karttracker.model.LaneKart;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
class LaneKartRepositoryTest {

    @Autowired
    private LaneKartRepository laneKartRepository;

    @Test
    void findsTheOldestAvailableUntrackedKartInTheLane() {
        laneKartRepository.saveAll(List.of(
                kart("kart-8", "Blue", true, true, Instant.parse("2026-01-01T10:02:00Z")),
                kart("kart-7", "Blue", true, true, Instant.parse("2026-01-01T10:01:00Z")),
                kart("kart-10", "Blue", false, true, Instant.parse("2026-01-01T10:00:00Z")),
                kart("kart-6", "Blue", false, false, Instant.parse("2026-01-01T10:00:00Z")),
                kart("kart-5", "Red", true, true, Instant.parse("2026-01-01T09:00:00Z"))
        ));

        LaneKart next = laneKartRepository
                .findFirstByLaneNameIgnoreCaseAndAvailableTrueOrderByQueuedAtAscIdAsc("blue")
                .orElseThrow();

        assertEquals("kart-7", next.getTrackingKey());
        assertEquals(
                List.of("kart-10", "kart-7", "kart-8", "kart-5"),
                laneKartRepository.findAllByAvailableTrueOrInBoxTrueOrderByLaneNameAscQueuedAtAscIdAsc().stream()
                        .map(LaneKart::getTrackingKey)
                        .toList());
    }

    private static LaneKart kart(
            String kartNumber, String laneName, boolean available, boolean inBox, Instant queuedAt) {
        return LaneKart.builder()
                .trackingKey(kartNumber)
                .laneName(laneName)
                .available(available)
                .inBox(inBox)
                .queuedAt(queuedAt)
                .build();
    }
}
