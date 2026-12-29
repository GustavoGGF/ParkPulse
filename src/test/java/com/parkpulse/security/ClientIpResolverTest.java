package com.parkpulse.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpResolverTest {

    private final ClientIpResolver resolver = new ClientIpResolver();

    @Test
    void returnsFirstIpFromXForwardedForHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "10.0.0.15, 172.16.0.1, 192.168.1.1");
        request.addHeader("X-Real-IP", "10.0.0.99");
        request.setRemoteAddr("127.0.0.1");

        assertThat(resolver.resolve(request)).isEqualTo("10.0.0.15");
    }

    @Test
    void fallsBackToXRealIpWhenXForwardedForIsBlank() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "  ,  ");
        request.addHeader("X-Real-IP", " 10.20.30.40 ");
        request.setRemoteAddr("127.0.0.1");

        assertThat(resolver.resolve(request)).isEqualTo("10.20.30.40");
    }

    @Test
    void fallsBackToRemoteAddrAndNormalizesIpv6Loopback() {
        MockHttpServletRequest fullLoopback = new MockHttpServletRequest();
        fullLoopback.setRemoteAddr("0:0:0:0:0:0:0:1");
        assertThat(resolver.resolve(fullLoopback)).isEqualTo("127.0.0.1");

        MockHttpServletRequest shortLoopback = new MockHttpServletRequest();
        shortLoopback.setRemoteAddr("::1");
        assertThat(resolver.resolve(shortLoopback)).isEqualTo("127.0.0.1");
    }

    @Test
    void returnsUnknownWhenRequestOrAddressIsMissing() {
        assertThat(resolver.resolve(null)).isEqualTo("Desconhecido");

        MockHttpServletRequest emptyRequest = new MockHttpServletRequest();
        emptyRequest.setRemoteAddr("   ");
        assertThat(resolver.resolve(emptyRequest)).isEqualTo("Desconhecido");
    }
}
