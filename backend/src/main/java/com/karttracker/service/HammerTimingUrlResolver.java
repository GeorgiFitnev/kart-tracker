package com.karttracker.service;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public final class HammerTimingUrlResolver {

    private static final String PAGE_HOST = "live.hammertiming.com";
    private static final String API_HOST = "liveapi.hammertiming.com";

    private HammerTimingUrlResolver() {}

    public static Connection resolve(String pageUrl) {
        if (pageUrl == null || pageUrl.isBlank()) {
            throw new IllegalArgumentException("Enter a HammerTiming live session link");
        }

        URI uri;
        try {
            uri = URI.create(pageUrl.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Enter a valid HammerTiming live session link");
        }

        if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || !PAGE_HOST.equalsIgnoreCase(uri.getHost())
                || uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("HammerTiming link must use live.hammertiming.com");
        }

        String path = uri.getPath();
        if (path == null) {
            throw new IllegalArgumentException("HammerTiming link must include its track path");
        }
        String[] segments = path.split("/", -1);
        if (segments.length == 3 && segments[2].isEmpty()) {
            segments = new String[] { segments[0], segments[1] };
        }
        if (segments.length != 2 || !segments[1].matches("[A-Za-z0-9-]+")) {
            throw new IllegalArgumentException("HammerTiming link must include one track path, such as /kartvolan");
        }

        String sessionId = findSessionId(uri.getRawQuery());
        String webSocketUrl = "wss://" + API_HOST + "/" + segments[1] + "/ws";
        return new Connection(webSocketUrl, sessionId);
    }

    private static String findSessionId(String rawQuery) {
        if (rawQuery != null) {
            for (String parameter : rawQuery.split("&")) {
                int separator = parameter.indexOf('=');
                String key = separator < 0 ? parameter : parameter.substring(0, separator);
                if (!"session".equals(URLDecoder.decode(key, StandardCharsets.UTF_8))) continue;

                String value = separator < 0 ? "" : URLDecoder.decode(
                        parameter.substring(separator + 1), StandardCharsets.UTF_8);
                try {
                    return UUID.fromString(value).toString();
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("HammerTiming link must include a valid session UUID");
                }
            }
        }
        throw new IllegalArgumentException("HammerTiming link must include a ?session=<UUID> parameter");
    }

    public record Connection(String webSocketUrl, String sessionId) {}
}
