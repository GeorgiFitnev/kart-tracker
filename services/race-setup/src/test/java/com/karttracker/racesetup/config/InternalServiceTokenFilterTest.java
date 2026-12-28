package com.karttracker.racesetup.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class InternalServiceTokenFilterTest {

    @Test
    void rejectsRequestsWithoutTheInternalToken() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter();
        ReflectionTestUtils.setField(filter, "expectedToken", "secret");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/internal/race-setups/session");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void permitsInternalRequestsWithTheConfiguredTokenAndHealthChecks() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter();
        ReflectionTestUtils.setField(filter, "expectedToken", "secret");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/internal/race-setups/session");
        request.addHeader(InternalServiceTokenFilter.TOKEN_HEADER, "secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());

        MockHttpServletRequest healthRequest = new MockHttpServletRequest();
        healthRequest.setRequestURI("/internal/health");
        MockFilterChain healthChain = new MockFilterChain();
        filter.doFilter(healthRequest, new MockHttpServletResponse(), healthChain);

        assertNotNull(healthChain.getRequest());
    }
}
