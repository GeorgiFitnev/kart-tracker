package com.karttracker.service;

import java.net.URI;
import java.util.Optional;

final class ApexAjaxPollProtocol {

    private static final String VERSION = "1.0.0";
    private static final String AJAX_PATH = "/live-timing/commonv2/functions/live_ajax.php";

    record Response(String initialization, String index, String frame) { }

    static final class State {
        private String initialization = "0";
        private String index = "0";
        private long counter = -1;
        private final long startedAtMillis;
        private final long clientId;
        private boolean initialSnapshotAccepted;

        State(long startedAtMillis, long clientId) {
            this.startedAtMillis = startedAtMillis;
            this.clientId = clientId;
        }

        URI nextRequest(URI webSocketUri, long nowMillis) {
            String scheme = webSocketUri.getScheme();
            boolean secure = "wss".equalsIgnoreCase(scheme);
            if (!secure && !"ws".equalsIgnoreCase(scheme)) {
                throw new IllegalArgumentException("Apex socket URL must use ws or wss");
            }
            String host = webSocketUri.getHost();
            int socketPort = webSocketUri.getPort();
            int portOffset = secure ? 1 : 2;
            if (host == null || socketPort < 1 || socketPort + portOffset > 65535) {
                throw new IllegalArgumentException("Apex socket URL must include a valid host and port");
            }

            counter++;
            long duration = Math.max(0, nowMillis - startedAtMillis);
            String requestScheme = secure ? "https" : "http";
            String query = "version=" + VERSION
                    + "&init=" + initialization
                    + "&index=" + index
                    + "&port=" + (socketPort + portOffset)
                    + "&counter=" + counter
                    + "&duration=" + duration
                    + "&id=" + clientId
                    + "&ignored=0";
            return URI.create(requestScheme + "://" + host + AJAX_PATH + "?" + query);
        }

        boolean accept(Response response) {
            initialization = response.initialization();
            index = response.index();
            if (!initialSnapshotAccepted && response.frame().contains("grid||")) {
                initialSnapshotAccepted = true;
                return true;
            }
            return false;
        }

        void rewindToStart() {
            if (initialSnapshotAccepted) index = "1";
        }
    }

    static Optional<Response> parseResponse(String body) {
        if (body == null || body.isEmpty()) return Optional.empty();

        int firstSeparator = body.indexOf('@');
        int secondSeparator = firstSeparator < 0 ? -1 : body.indexOf('@', firstSeparator + 1);
        if (firstSeparator <= 0 || secondSeparator <= firstSeparator + 1) {
            throw new IllegalArgumentException("Malformed Apex polling response");
        }

        return Optional.of(new Response(
                body.substring(0, firstSeparator),
                body.substring(firstSeparator + 1, secondSeparator),
                body.substring(secondSeparator + 1)));
    }

    private ApexAjaxPollProtocol() { }
}
