package com.karttracker.service;

import java.net.URI;

public final class KebBlueprintEligibility {

    private static final String HOST = "www.apex-timing.com";
    private static final String PATH = "/live-timing/karting-events-bulgaria";

    private KebBlueprintEligibility() { }

    public static boolean matches(String timingUrl) {
        if (timingUrl == null || timingUrl.isBlank()) return false;
        try {
            URI uri = URI.create(timingUrl.trim());
            String path = uri.getPath();
            return "https".equalsIgnoreCase(uri.getScheme())
                    && HOST.equalsIgnoreCase(uri.getHost())
                    && path != null
                    && PATH.equals(path.replaceAll("/+$", ""));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
