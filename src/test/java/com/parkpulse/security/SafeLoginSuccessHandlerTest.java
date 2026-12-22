package com.parkpulse.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;

class SafeLoginSuccessHandlerTest {

    @Test
    void redirectsToSameOriginSavedRequestWithQueryString() throws Exception {
        RequestCache requestCache = mock(RequestCache.class);
        SavedRequest savedRequest = mock(SavedRequest.class);
        MockHttpServletRequest request = createRequest("http", "localhost", 80);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(requestCache.getRequest(request, response)).thenReturn(savedRequest);
        when(savedRequest.getRedirectUrl()).thenReturn("http://localhost:80/machines/57?tab=ad");

        SafeLoginSuccessHandler handler = new SafeLoginSuccessHandler(requestCache);
        handler.onAuthenticationSuccess(request, response, new TestingAuthenticationToken("admin", "pass"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/machines/57?tab=ad");
        verify(requestCache).removeRequest(request, response);
    }

    @Test
    void redirectsToRelativeSavedRequestWithQueryString() throws Exception {
        RequestCache requestCache = mock(RequestCache.class);
        SavedRequest savedRequest = mock(SavedRequest.class);
        MockHttpServletRequest request = createRequest("http", "localhost", 8080);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(requestCache.getRequest(request, response)).thenReturn(savedRequest);
        when(savedRequest.getRedirectUrl()).thenReturn("/divergences?status=OPEN");

        SafeLoginSuccessHandler handler = new SafeLoginSuccessHandler(requestCache);
        handler.onAuthenticationSuccess(request, response, new TestingAuthenticationToken("admin", "pass"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/divergences?status=OPEN");
        verify(requestCache).removeRequest(request, response);
    }

    @Test
    void redirectsToRootWhenNoSavedRequestExists() throws Exception {
        RequestCache requestCache = mock(RequestCache.class);
        MockHttpServletRequest request = createRequest("http", "localhost", 8080);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(requestCache.getRequest(request, response)).thenReturn(null);

        SafeLoginSuccessHandler handler = new SafeLoginSuccessHandler(requestCache);
        handler.onAuthenticationSuccess(request, response, new TestingAuthenticationToken("admin", "pass"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://evil.com/machines/57",
        "http://evil.com/machines/57",
        "http://localhost:9999/machines/57",
        "https://localhost/machines/57",
        "//evil.com/x",
        "/\\evil.com",
        "javascript:alert(1)",
        "data:text/html,<h1>hi</h1>",
        "http://localhost/machines/57\r\nX-Injected: 1",
        "http://[invalid",
        "/error",
        "/login",
        "/css/app.css",
        "/favicon.ico"
    })
    void fallsBackToRootForOpenRedirectOrExcludedUrls(String candidateUrl) {
        RequestCache requestCache = mock(RequestCache.class);
        SafeLoginSuccessHandler handler = new SafeLoginSuccessHandler(requestCache);
        MockHttpServletRequest request = createRequest("http", "localhost", 80);

        assertThat(handler.resolveSafeRedirectUrl(candidateUrl, request)).isEqualTo("/");
    }

    @Test
    void treatsDefaultHttpsPortAsMatchingOrigin() {
        RequestCache requestCache = mock(RequestCache.class);
        SafeLoginSuccessHandler handler = new SafeLoginSuccessHandler(requestCache);
        MockHttpServletRequest request = createRequest("https", "parkpulse.local", 443);

        assertThat(handler.resolveSafeRedirectUrl("https://parkpulse.local/machines/57", request))
                .isEqualTo("/machines/57");
    }

    private MockHttpServletRequest createRequest(String scheme, String host, int port) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setScheme(scheme);
        request.setServerName(host);
        request.setServerPort(port);
        return request;
    }
}
