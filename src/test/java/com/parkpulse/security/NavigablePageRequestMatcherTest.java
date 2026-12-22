package com.parkpulse.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class NavigablePageRequestMatcherTest {

    private final NavigablePageRequestMatcher matcher = new NavigablePageRequestMatcher();

    @Test
    void matchesNavigableGetPageWithOrWithoutQueryString() {
        MockHttpServletRequest machineRequest = new MockHttpServletRequest("GET", "/machines/57");
        MockHttpServletRequest divergencesRequest = new MockHttpServletRequest("GET", "/divergences");
        divergencesRequest.setQueryString("status=OPEN");

        assertThat(matcher.matches(machineRequest)).isTrue();
        assertThat(matcher.matches(divergencesRequest)).isTrue();
    }

    @Test
    void matchesNavigableGetPageWithContextPath() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app/machines/57");
        request.setContextPath("/app");

        assertThat(matcher.matches(request)).isTrue();
    }

    @Test
    void rejectsNonGetRequests() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/sync");

        assertThat(matcher.matches(request)).isFalse();
    }

    @Test
    void rejectsHtmxFragmentRequests() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/machines/57");
        request.addHeader("HX-Request", "true");

        assertThat(matcher.matches(request)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/login",
        "/logout",
        "/error",
        "/error/404",
        "/favicon.ico",
        "/css/app.css",
        "/js/app.js",
        "/images/logo.png",
        "/webjars/htmx.js"
    })
    void rejectsExcludedPaths(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);

        assertThat(matcher.matches(request)).isFalse();
    }

    @Test
    void rejectsNullOrBlankPath() {
        assertThat(NavigablePageRequestMatcher.isExcludedPath(null)).isTrue();
        assertThat(NavigablePageRequestMatcher.isExcludedPath("   ")).isTrue();
    }
}
