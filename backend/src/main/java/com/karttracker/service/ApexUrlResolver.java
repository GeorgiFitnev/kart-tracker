package com.karttracker.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns whatever the user typed into the WebSocket URL of an Apex Timing feed.
 *
 * Accepted input:
 *   8013                                   -> wss://live-data.apex-timing.com:8013/
 *   live-data.apex-timing.com:8013         -> wss://live-data.apex-timing.com:8013/
 *   wss://live-data.apex-timing.com:8013/  -> unchanged
 *   https://www.apex-timing.com/live-timing/<track>/index.html
 *                                          -> the page (and its apex-timing.com scripts) are downloaded
 *                                             and searched for the socket port (best effort)
 */
public final class ApexUrlResolver {

    static final String DEFAULT_HOST = "live-data.apex-timing.com";
    private static final int MAX_SCRIPTS = 6;
    private static final int MAX_BYTES = 2_000_000;

    private static final Pattern FULL_URL   = Pattern.compile("(?i)wss?://([A-Za-z0-9.-]+):(\\d{2,5})");
    private static final Pattern HOST_PORT  = Pattern.compile("(?i)(live-data\\.apex-timing\\.com)\\D{0,4}(\\d{4,5})");
    private static final Pattern CONFIG_PORT_VAR = Pattern.compile("(?i)\\bconfigPort[\"']?\\s*[:=]\\s*[\"']?(\\d{4,5})\\b");
    private static final Pattern PORT_VAR   = Pattern.compile("(?i)\\bport\\w*[\"']?\\s*[:=]\\s*[\"']?(\\d{4,5})\\b");
    private static final Pattern SCRIPT_SRC = Pattern.compile("(?i)<script[^>]+src=[\"']([^\"']+)[\"']");

    private ApexUrlResolver() { }

    /** @throws IllegalArgumentException with a user-readable message if no URL can be determined */
    public static String resolve(String input) {
        String normalized = normalize(input);
        if (normalized != null) return normalized;
        URI page;
        try {
            page = URI.create(input.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("That link is not a valid URL");
        }
        return fromPage(page);
    }

    static Optional<String> pageOrigin(String input) {
        if (input == null || input.isBlank()) return Optional.empty();
        URI page = URI.create(input.trim());
        String scheme = page.getScheme();
        String host = page.getHost();
        if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || !isApexHost(host)) {
            return Optional.empty();
        }

        String origin = scheme.toLowerCase(Locale.ROOT) + "://" + host.toLowerCase(Locale.ROOT);
        if (page.getPort() >= 0) origin += ":" + page.getPort();
        return Optional.of(origin);
    }

    /** Returns the ws(s) URL for direct input, or null if the input is a page link that must be downloaded. */
    static String normalize(String input) {
        if (input == null || input.isBlank()) throw new IllegalArgumentException("Timing URL is empty");
        String s = input.trim();
        if (s.matches("(?i)wss?://.+"))                 return s;
        if (s.matches("\\d{2,5}"))                      return "wss://" + DEFAULT_HOST + ":" + s + "/";
        if (s.matches("[A-Za-z0-9.-]+:\\d{2,5}"))       return "wss://" + s + "/";
        if (s.matches("(?i)https?://.+"))               return null;
        throw new IllegalArgumentException(
                "Enter a port number (e.g. 8013), a wss:// URL, or the live-timing page link");
    }

    /** Looks for the socket address in page or script text. */
    static Optional<String> extractWsUrl(String text) {
        Matcher m = FULL_URL.matcher(text);
        while (m.find()) {
            if (isApexHost(m.group(1))) return Optional.of("wss://" + m.group(1) + ":" + m.group(2) + "/");
        }
        m = HOST_PORT.matcher(text);
        if (m.find()) return Optional.of("wss://" + m.group(1) + ":" + m.group(2) + "/");

        m = CONFIG_PORT_VAR.matcher(text);
        if (m.find()) {
            // Apex configPort is the AJAX port; its secure WebSocket uses the port three higher.
            int websocketPort = Integer.parseInt(m.group(1)) + 3;
            return Optional.of("wss://" + DEFAULT_HOST + ":" + websocketPort + "/");
        }

        m = PORT_VAR.matcher(text);
        if (m.find()) return Optional.of("wss://" + DEFAULT_HOST + ":" + m.group(1) + "/");

        return Optional.empty();
    }

    private static String fromPage(URI page) {
        if (!isApexHost(page.getHost())) {
            throw new IllegalArgumentException("Only apex-timing.com live-timing links are supported");
        }
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        try {
            FetchedPage fetchedPage;
            try {
                fetchedPage = fetch(client, page);
            } catch (HttpStatusException e) {
                if (e.statusCode() != 403) throw e;

                URI configUri = configScriptUri(page);
                try {
                    Optional<String> found = extractWsUrl(fetch(client, configUri).body());
                    if (found.isPresent()) return found.get();
                } catch (IOException configError) {
                    throw new IOException(
                            "HTTP 403 for the live-timing page; could not read its track configuration: "
                                    + configError.getMessage(),
                            e);
                }
                throw new IOException(
                        "HTTP 403 for the live-timing page; no socket port was found in " + configUri,
                        e);
            }
            String html = fetchedPage.body();
            Optional<String> found = extractWsUrl(html);
            if (found.isPresent()) return found.get();

            Matcher m = SCRIPT_SRC.matcher(html);
            int fetched = 0;
            while (m.find() && fetched < MAX_SCRIPTS) {
                URI script;
                try {
                    script = fetchedPage.uri().resolve(m.group(1));
                } catch (IllegalArgumentException e) {
                    continue;
                }
                if (!isApexHost(script.getHost())) continue;
                fetched++;
                try {
                    found = extractWsUrl(fetch(client, script).body());
                } catch (IOException e) {
                    continue;
                }
                if (found.isPresent()) return found.get();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not load the live-timing page: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalArgumentException("Interrupted while loading the live-timing page");
        }
        throw new IllegalArgumentException(
                "Could not find the socket port in that page. Enter the port number instead "
                + "(DevTools → Network → WS shows wss://live-data.apex-timing.com:PORT/).");
    }

    private static FetchedPage fetch(HttpClient client, URI uri) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", "Mozilla/5.0 (compatible; KartTracker)")
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) throw new HttpStatusException(response.statusCode(), uri);
        String body = response.body();
        return new FetchedPage(response.uri(), body.length() > MAX_BYTES ? body.substring(0, MAX_BYTES) : body);
    }

    static URI configScriptUri(URI page) {
        String path = page.getPath();
        if (path == null || path.isBlank()) path = "/";
        String lastSegment = path.substring(path.lastIndexOf('/') + 1);
        String directory = path.endsWith("/")
                ? path
                : lastSegment.matches("(?i).+\\.html?")
                        ? path.substring(0, path.lastIndexOf('/') + 1)
                        : path + "/";
        return page.resolve(directory + "javascript/config.js");
    }

    private static boolean isApexHost(String host) {
        return host != null && (host.equalsIgnoreCase("apex-timing.com") || host.toLowerCase().endsWith(".apex-timing.com"));
    }

    private static final class HttpStatusException extends IOException {
        private final int statusCode;

        private HttpStatusException(int statusCode, URI uri) {
            super("HTTP " + statusCode + " for " + uri);
            this.statusCode = statusCode;
        }

        int statusCode() {
            return statusCode;
        }
    }

    private record FetchedPage(URI uri, String body) { }
}
