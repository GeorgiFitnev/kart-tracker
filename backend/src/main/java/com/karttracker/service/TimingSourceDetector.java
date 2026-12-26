package com.karttracker.service;

import com.karttracker.model.Lap;

import java.net.URI;
import java.util.Locale;

public final class TimingSourceDetector {

    private TimingSourceDetector() {}

    public static Lap.TimingSource detect(String link) {
        if (link == null || link.isBlank()) {
            throw new IllegalArgumentException("Live timing link is required");
        }

        final URI uri;
        try {
            uri = URI.create(link.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Enter a valid live timing link");
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (host == null
                || (!"http".equalsIgnoreCase(scheme)
                && !"https".equalsIgnoreCase(scheme)
                && !"ws".equalsIgnoreCase(scheme)
                && !"wss".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException(
                    "This timing provider is not supported. Paste an Apex Timing or HammerTiming live link.");
        }

        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (normalizedHost.equals("apex-timing.com")
                || normalizedHost.endsWith(".apex-timing.com")) {
            if (link.trim().matches("\\d{2,5}")) {
                throw new IllegalArgumentException(
                        "Enter a full live timing link. Bare port numbers are not supported.");
            }
            return Lap.TimingSource.APEX_TIMING;
        }
        if (normalizedHost.equals("hammertiming.com")
                || normalizedHost.endsWith(".hammertiming.com")) {
            return Lap.TimingSource.HAMMER_TIMING;
        }
        throw new IllegalArgumentException(
                "This timing provider is not supported. Paste an Apex Timing or HammerTiming live link.");
    }
}
