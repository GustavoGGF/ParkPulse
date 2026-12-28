package com.parkpulse.security;

import com.parkpulse.config.ObservabilityProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Autentica requisições de scraping em {@code /actuator/prometheus} via Bearer Token
 * configurado em {@code parkpulse.observability.prometheus-scrape-token}.
 */
public class PrometheusScrapeAuthFilter extends OncePerRequestFilter {

    private static final String PROMETHEUS_PATH = "/actuator/prometheus";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String SCRAPER_PRINCIPAL = "prometheus-scraper";
    private static final String SCRAPER_ROLE = "ROLE_METRICS_SCRAPER";

    private final byte[] expectedTokenBytes;

    public PrometheusScrapeAuthFilter(ObservabilityProperties properties) {
        String token = properties != null ? properties.prometheusScrapeToken() : "";
        this.expectedTokenBytes = token.isBlank() ? new byte[0] : token.getBytes(StandardCharsets.UTF_8);
    }

    /** Valida o header {@code Authorization: Bearer <token>} para o endpoint Prometheus. */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (expectedTokenBytes.length > 0 && isPrometheusPath(request)) {
            String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)) {
                String providedToken = authHeader.substring(BEARER_PREFIX.length()).trim();
                byte[] providedBytes = providedToken.getBytes(StandardCharsets.UTF_8);
                if (MessageDigest.isEqual(providedBytes, expectedTokenBytes)) {
                    UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                            SCRAPER_PRINCIPAL,
                            null,
                            List.of(new SimpleGrantedAuthority(SCRAPER_ROLE)));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    private boolean isPrometheusPath(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        String uri = request.getRequestURI();
        String path = (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath))
                ? uri.substring(contextPath.length())
                : uri;
        return PROMETHEUS_PATH.equals(path);
    }
}
