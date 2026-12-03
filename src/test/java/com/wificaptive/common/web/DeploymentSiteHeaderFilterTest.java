package com.wificaptive.common.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DeploymentSiteHeaderFilterTest {

    @Test
    void addsDeploymentSiteHeaderToResponse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new DeploymentSiteHeaderFilter(" dr ").doFilter(
                new MockHttpServletRequest("GET", "/api/health"),
                response,
                new MockFilterChain()
        );

        assertEquals("DR", response.getHeader(DeploymentSiteHeaderFilter.HEADER_NAME));
    }

    @Test
    void usesUnknownWhenSiteIsBlank() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new DeploymentSiteHeaderFilter(" ").doFilter(
                new MockHttpServletRequest("GET", "/api/health"),
                response,
                new MockFilterChain()
        );

        assertEquals("UNKNOWN", response.getHeader(DeploymentSiteHeaderFilter.HEADER_NAME));
    }

    @Test
    void rejectsUnsupportedDeploymentSite() {
        assertThrows(IllegalArgumentException.class, () -> new DeploymentSiteHeaderFilter("some-host"));
    }
}
