package com.karttracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class StrategyServiceClientTest {

    @Test
    void forwardsValidationToThePrivateStrategyService() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        StrategyServiceClient client = new StrategyServiceClient(
                builder, new ObjectMapper(), "http://strategy", "secret");
        server.expect(requestTo("http://strategy/internal/strategy/validate"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "secret"))
                .andRespond(withSuccess(
                        "{\"errors\":[],\"driverTotals\":{\"driver-1\":60}}",
                        MediaType.APPLICATION_JSON));

        var result = client.validate(new ObjectMapper().readTree("{\"category\":\"PRO\"}"));

        assertEquals(60, result.path("driverTotals").path("driver-1").asInt());
        server.verify();
    }
}
