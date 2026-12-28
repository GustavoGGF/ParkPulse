package com.parkpulse.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.config.ObservabilityProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Testes unitários para {@link PrometheusScrapeAuthFilter}. */
class PrometheusScrapeAuthFilterTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldAuthenticateWithValidBearerTokenOnPrometheusPath() throws Exception {
        PrometheusScrapeAuthFilter filter =
                new PrometheusScrapeAuthFilter(new ObservabilityProperties("secret-token", false, 30));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/prometheus");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer secret-token");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getName()).isEqualTo("prometheus-scraper");
        assertThat(auth.getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_METRICS_SCRAPER");
    }

    @Test
    void shouldNotAuthenticateWithInvalidTokenMissingHeaderOrBlankConfig() throws Exception {
        PrometheusScrapeAuthFilter filter =
                new PrometheusScrapeAuthFilter(new ObservabilityProperties("secret-token", false, 30));

        MockHttpServletRequest wrongToken = new MockHttpServletRequest("GET", "/actuator/prometheus");
        wrongToken.addHeader(HttpHeaders.AUTHORIZATION, "Bearer wrong");
        filter.doFilter(wrongToken, new MockHttpServletResponse(), new MockFilterChain());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        MockHttpServletRequest missingHeader = new MockHttpServletRequest("GET", "/actuator/prometheus");
        filter.doFilter(missingHeader, new MockHttpServletResponse(), new MockFilterChain());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        PrometheusScrapeAuthFilter blankTokenFilter =
                new PrometheusScrapeAuthFilter(new ObservabilityProperties("   ", false, 30));
        MockHttpServletRequest anyRequest = new MockHttpServletRequest("GET", "/actuator/prometheus");
        anyRequest.addHeader(HttpHeaders.AUTHORIZATION, "Bearer anything");
        blankTokenFilter.doFilter(anyRequest, new MockHttpServletResponse(), new MockFilterChain());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void shouldIgnoreNonPrometheusPaths() throws Exception {
        PrometheusScrapeAuthFilter filter =
                new PrometheusScrapeAuthFilter(new ObservabilityProperties("secret-token", false, 30));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/dashboard");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer secret-token");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
