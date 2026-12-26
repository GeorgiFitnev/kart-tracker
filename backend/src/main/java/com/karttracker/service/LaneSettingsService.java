package com.karttracker.service;

import com.karttracker.model.LaneSetting;
import com.karttracker.repository.LaneSettingRepository;
import com.karttracker.repository.LaneKartRepository;
import com.karttracker.repository.PitStopRepository;
import com.karttracker.model.LaneKart;
import com.karttracker.model.PitStop;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class LaneSettingsService {

    private static final List<String> DEFAULT_LANES = List.of("Blue", "Green", "Red");

    private final LaneSettingRepository laneSettingRepository;
    private final LaneKartRepository laneKartRepository;
    private final PitStopRepository pitStopRepository;

    @Transactional(readOnly = true)
    public List<String> getLaneNames() {
        List<LaneSetting> settings = laneSettingRepository.findAllByOrderBySortOrderAsc();
        return settings.isEmpty()
                ? DEFAULT_LANES
                : settings.stream().map(LaneSetting::getName).toList();
    }

    @Transactional
    public List<String> replaceLaneNames(List<String> requestedNames) {
        if (requestedNames == null || requestedNames.isEmpty() || requestedNames.size() > 3) {
            throw new IllegalArgumentException("Configure between one and three lanes");
        }

        List<String> names = requestedNames.stream()
                .map(name -> name == null ? "" : name.trim())
                .toList();
        Set<String> normalizedNames = new HashSet<>();
        for (String name : names) {
            if (name.isBlank() || name.length() > 40) {
                throw new IllegalArgumentException("Lane names must contain 1 to 40 characters");
            }
            if (!normalizedNames.add(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Lane names must be unique");
            }
        }

        List<LaneSetting> previous = laneSettingRepository.findAllByOrderBySortOrderAsc();
        List<String> previousNames = previous.isEmpty()
                ? DEFAULT_LANES
                : previous.stream().map(LaneSetting::getName).toList();

        for (int index = names.size(); index < previousNames.size(); index++) {
            String removedName = previousNames.get(index);
            boolean assignedInBox = laneKartRepository.findAll().stream()
                    .anyMatch(kart -> !kart.isAvailable() && kart.isInBox()
                            && removedName.equalsIgnoreCase(kart.getLaneName()));
            if (assignedInBox) {
                throw new IllegalStateException("Cannot remove lane with karts assigned to a transponder");
            }
            laneKartRepository.findAll().stream()
                    .filter(kart -> removedName.equalsIgnoreCase(kart.getLaneName()) && kart.isAvailable())
                    .forEach(laneKartRepository::delete);
        }

        for (LaneKart kart : laneKartRepository.findAll()) {
            for (int index = 0; index < previousNames.size() && index < names.size(); index++) {
                if (previousNames.get(index).equalsIgnoreCase(kart.getLaneName())) {
                    kart.setLaneName(names.get(index));
                    laneKartRepository.save(kart);
                    break;
                }
            }
        }
        for (PitStop stop : pitStopRepository.findAll()) {
            for (int index = 0; index < previousNames.size() && index < names.size(); index++) {
                if (previousNames.get(index).equalsIgnoreCase(stop.getLaneName())) {
                    stop.setLaneName(names.get(index));
                }
                if (previousNames.get(index).equalsIgnoreCase(stop.getCompletedPhysicalKartLaneName())) {
                    stop.setCompletedPhysicalKartLaneName(names.get(index));
                }
            }
            pitStopRepository.save(stop);
        }

        laneSettingRepository.deleteAllInBatch();
        List<LaneSetting> settings = java.util.stream.IntStream.range(0, names.size())
                .mapToObj(index -> LaneSetting.builder()
                        .name(names.get(index))
                        .sortOrder(index)
                        .build())
                .toList();
        laneSettingRepository.saveAll(settings);
        return names;
    }

    @Transactional(readOnly = true)
    public String requireConfiguredLane(String requestedName) {
        if (requestedName == null || requestedName.isBlank()) {
            throw new IllegalArgumentException("Choose a lane");
        }
        return getLaneNames().stream()
                .filter(name -> name.equalsIgnoreCase(requestedName.trim()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("That lane is not configured"));
    }
}
