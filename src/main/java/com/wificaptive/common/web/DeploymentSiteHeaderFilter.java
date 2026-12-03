package com.wificaptive.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DeploymentSiteHeaderFilter extends OncePerRequestFilter {

    static final String HEADER_NAME = "X-Wifi-Deployment-Site";
    private static final Set<String> ALLOWED_SITES = Set.of("DC", "DR", "LOCAL", "UNKNOWN");

    private final String deploymentSite;

    public DeploymentSiteHeaderFilter(@Value("${app.deployment-site:UNKNOWN}") String deploymentSite) {
        this.deploymentSite = normalize(deploymentSite);
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        response.setHeader(HEADER_NAME, deploymentSite);
        filterChain.doFilter(request, response);
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "UNKNOWN";
        }

        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_SITES.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported deployment site: " + value);
        }
        return normalized;
    }
}
