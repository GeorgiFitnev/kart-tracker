package com.karttracker.config;

import com.karttracker.model.Lap;
import com.karttracker.repository.LapRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class LapDuplicateCleanup implements ApplicationRunner {

    private final LapRepository lapRepository;
    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Map<String, List<Lap>> grouped = new LinkedHashMap<>();
        for (Lap lap : lapRepository.findAll()) {
            String key = lap.getSessionId() + "\u001f" + lap.getKartNumber() + "\u001f" + lap.getLapNumber();
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(lap);
        }

        int removed = 0;
        for (List<Lap> copies : grouped.values()) {
            if (copies.size() < 2) continue;

            Lap keeper = copies.stream()
                    .filter(lap -> lap.getId() != null)
                    .min((left, right) -> left.getId().compareTo(right.getId()))
                    .orElse(copies.get(0));
            boolean pitLap = copies.stream().anyMatch(Lap::isPitLap);
            boolean autoDetected = copies.stream().anyMatch(Lap::isPitLapAutoDetected);
            boolean manuallySet = copies.stream().anyMatch(Lap::isPitLapManuallySet);

            keeper.setPitLap(pitLap);
            keeper.setPitLapAutoDetected(autoDetected);
            keeper.setPitLapManuallySet(manuallySet);
            lapRepository.save(keeper);

            for (Lap copy : copies) {
                if (!copy.getId().equals(keeper.getId())) {
                    lapRepository.delete(copy);
                    removed++;
                }
            }
        }

        if (removed > 0) {
            log.info("Removed {} duplicate lap rows before applying lap uniqueness", removed);
        }

        try {
            jdbcTemplate.execute(
                    "ALTER TABLE laps ADD CONSTRAINT uk_laps_session_kart_lap "
                            + "UNIQUE (session_id, kart_number, lap_number)");
        } catch (RuntimeException ignored) {
            log.debug("Lap uniqueness constraint already exists or could not be added");
        }
    }
}
