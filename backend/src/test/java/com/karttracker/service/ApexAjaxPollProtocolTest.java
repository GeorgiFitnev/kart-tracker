package com.karttracker.service;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApexAjaxPollProtocolTest {

    @Test
    void initialPollUsesApexHttpsEndpointAndPollingPort() {
        ApexAjaxPollProtocol.State state = new ApexAjaxPollProtocol.State(1_000, 123_456_789);

        URI request = state.nextRequest(
                URI.create("wss://live-data.apex-timing.com:10053/"), 1_000);

        assertEquals("https://live-data.apex-timing.com/live-timing/commonv2/functions/live_ajax.php"
                        + "?version=1.0.0&init=0&index=0&port=10054&counter=0&duration=0&id=123456789&ignored=0",
                request.toString());
    }

    @Test
    void pollResponseUpdatesStateAndPreservesTheFramePayload() {
        ApexAjaxPollProtocol.State state = new ApexAjaxPollProtocol.State(1_000, 7);
        ApexAjaxPollProtocol.Response response =
                ApexAjaxPollProtocol.parseResponse("31@7633@r17119c9|in|0:03").orElseThrow();

        state.accept(response);

        assertEquals("31", response.initialization());
        assertEquals("7633", response.index());
        assertEquals("r17119c9|in|0:03", response.frame());
        URI nextRequest = state.nextRequest(
                URI.create("wss://live-data.apex-timing.com:10053/"), 2_000);
        assertTrue(nextRequest.getQuery().contains("init=31&index=7633"));
    }

    @Test
    void initialGridIsFollowedByHistoryReplayFromIndexOne() {
        ApexAjaxPollProtocol.State state = new ApexAjaxPollProtocol.State(1_000, 7);
        URI socket = URI.create("wss://live-data.apex-timing.com:10053/");
        state.nextRequest(socket, 1_000);

        assertTrue(state.accept(ApexAjaxPollProtocol.parseResponse(
                "31@14469@init|r|\ngrid||<tbody></tbody>").orElseThrow()));
        state.rewindToStart();
        URI historyRequest = state.nextRequest(socket, 2_000);
        assertTrue(historyRequest.getQuery().contains("init=31&index=1"));

        assertFalse(state.accept(ApexAjaxPollProtocol.parseResponse(
                "31@14525@r17120|*|64848|").orElseThrow()));
        URI nextRequest = state.nextRequest(socket, 3_000);
        assertTrue(nextRequest.getQuery().contains("init=31&index=14525"));
    }

    @Test
    void ignoresEmptyPollAndRejectsMalformedResponse() {
        assertTrue(ApexAjaxPollProtocol.parseResponse("").isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> ApexAjaxPollProtocol.parseResponse("unexpected-response"));
    }
}
