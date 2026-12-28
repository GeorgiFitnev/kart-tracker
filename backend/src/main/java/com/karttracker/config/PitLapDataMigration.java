package com.karttracker.config;

import com.karttracker.model.Lap;
import com.karttracker.repository.LapRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@RequiredArgsConstructor
public class PitLapDataMigration {

    private final LapRepository lapRepository;

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void clearLegacyHeuristicFlags() {
        List<Lap> laps = lapRepository.findAll();
        for (Lap lap : laps) {
            if (lap.isPitLapAutoDetected() && !lap.isPitLapManuallySet()) {
                lap.setPitLap(false);
                lap.setPitLapAutoDetected(false);
                lap.setPitLapSource(null);
            }
        }
        lapRepository.saveAll(laps);
    }
}
