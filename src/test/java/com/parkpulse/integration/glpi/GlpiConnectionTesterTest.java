package com.parkpulse.integration.glpi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

class GlpiConnectionTesterTest {

    private HttpClient httpClient;
    private GlpiConnectionTester tester;

    @BeforeEach
    void setUp() {
        httpClient = mock(HttpClient.class);
        ObjectMapper mapper = new ObjectMapper();
        tester = new GlpiConnectionTester(httpClient, mapper, new GlpiResponseParser(mapper));
    }

    @Test
    void shouldFailWhenSettingsAreNotConfigured() {
        GlpiProperties empty = new GlpiProperties(
                true, GlpiApiVersion.V2, "", null, null, null, null, null, null, "api", 100, 5000, 15000);
        GlpiConnectionTestResult result = tester.testConnection(empty);
        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("Preencha a URL Base");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSucceedForV2ClientCredentialsGrant() throws Exception {
        GlpiProperties v2 = new GlpiProperties(
                true, GlpiApiVersion.V2, "https://glpi.corp.local/api.php/v2.3",
                null, null, "cid", "csec", null, null, "api", 100, 5000, 15000);

        HttpResponse<String> tokenResp = mockResponse(200, "{\"access_token\":\"tok-123\"}");
        HttpResponse<String> compResp = mockResponse(200, "[{\"id\":1,\"name\":\"PC-01\"}]");
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(tokenResp, compResp);

        GlpiConnectionTestResult result = tester.testConnection(v2);

        assertThat(result.success()).isTrue();
        assertThat(result.sampleCount()).isEqualTo(1);
        verify(httpClient, times(2)).send(any(HttpRequest.class), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSucceedForV2PasswordGrant() throws Exception {
        GlpiProperties v2 = new GlpiProperties(
                true, GlpiApiVersion.V2, "https://glpi.corp.local/api.php/v2.3",
                null, null, "cid", "csec", "svc", "pwd", "api", 100, 5000, 15000);

        HttpResponse<String> tokenResp = mockResponse(200, "{\"access_token\":\"tok-456\"}");
        HttpResponse<String> compResp = mockResponse(200, "[]");
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(tokenResp, compResp);

        GlpiConnectionTestResult result = tester.testConnection(v2);

        assertThat(result.success()).isTrue();
        assertThat(result.sampleCount()).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldFailWhenV2OAuthReturnsUnauthorized() throws Exception {
        GlpiProperties v2 = new GlpiProperties(
                true, GlpiApiVersion.V2, "https://glpi.corp.local/api.php/v2.3",
                null, null, "cid", "csec", null, null, "api", 100, 5000, 15000);

        HttpResponse<String> tokenResp = mockResponse(401, "{\"error\":\"invalid_client\"}");
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(tokenResp);

        GlpiConnectionTestResult result = tester.testConnection(v2);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("HTTP 401").contains("OAuth2");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldFailWhenV2ComputersEndpointReturnsForbidden() throws Exception {
        GlpiProperties v2 = new GlpiProperties(
                true, GlpiApiVersion.V2, "https://glpi.corp.local/api.php/v2.3",
                null, null, "cid", "csec", null, null, "api", 100, 5000, 15000);

        HttpResponse<String> tokenResp = mockResponse(200, "{\"access_token\":\"tok-123\"}");
        HttpResponse<String> compResp = mockResponse(403, "{\"error\":\"forbidden\"}");
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(tokenResp, compResp);

        GlpiConnectionTestResult result = tester.testConnection(v2);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("HTTP 403").contains("/Assets/Computer");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldSucceedForV1AndKillSession() throws Exception {
        GlpiProperties v1 = new GlpiProperties(
                true, GlpiApiVersion.V1, "https://glpi.corp.local/apirest.php",
                "app-tok", "user-tok", null, null, null, null, "api", 100, 5000, 15000);

        HttpResponse<Object> initResp = (HttpResponse) mockResponse(200, "{\"session_token\":\"sess-1\"}");
        HttpResponse<Object> compResp = (HttpResponse) mockResponse(206, "[{\"id\":10,\"name\":\"NB-10\"}]");
        HttpResponse<Object> killResp = mock(HttpResponse.class);
        when(httpClient.send(any(HttpRequest.class), any()))
                .thenReturn(initResp, compResp, killResp);

        GlpiConnectionTestResult result = tester.testConnection(v1);

        assertThat(result.success()).isTrue();
        assertThat(result.sampleCount()).isEqualTo(1);
        verify(httpClient, times(3)).send(any(HttpRequest.class), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldFailWhenV1InitSessionFails() throws Exception {
        GlpiProperties v1 = new GlpiProperties(
                true, GlpiApiVersion.V1, "https://glpi.corp.local/apirest.php",
                "app-tok", "user-tok", null, null, null, null, "api", 100, 5000, 15000);

        HttpResponse<String> initResp = mockResponse(401, "[]");
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(initResp);

        GlpiConnectionTestResult result = tester.testConnection(v1);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("HTTP 401").contains("initSession");
    }

    @Test
    void shouldHandleNetworkExceptionGracefully() throws Exception {
        GlpiProperties v2 = new GlpiProperties(
                true, GlpiApiVersion.V2, "https://glpi.corp.local/api.php/v2.3",
                null, null, "cid", "csec", null, null, "api", 100, 5000, 15000);

        when(httpClient.send(any(HttpRequest.class), any()))
                .thenThrow(new IOException("Connection refused"));

        GlpiConnectionTestResult result = tester.testConnection(v2);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("Connection refused");
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> mockResponse(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }
}
