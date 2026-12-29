package com.parkpulse.security;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.security.web.session.HttpSessionIdChangedEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActiveSessionRegistryTest {

    @Mock
    private ClientIpResolver clientIpResolver;

    @Mock
    private ClientHostnameResolver clientHostnameResolver;

    private final Instant t0 = Instant.parse("2026-12-29T13:00:00Z");

    @Test
    void distinguishesMultipleSessionsForSameUserByIpAndHostname() {
        Clock clock = Clock.fixed(t0, ZoneOffset.UTC);
        ActiveSessionRegistry registry = new ActiveSessionRegistry(clientIpResolver, clientHostnameResolver, clock);

        MockHttpServletRequest req1 = requestWithSession("sess-1");
        MockHttpServletRequest req2 = requestWithSession("sess-2");
        Authentication auth = auth("admin", UserRole.ADMIN);

        when(clientIpResolver.resolve(req1)).thenReturn("10.0.0.10");
        when(clientHostnameResolver.resolve("10.0.0.10"))
                .thenReturn(new ClientHostnameResolver.ResolvedHost("WS-01", 10L));
        when(clientIpResolver.resolve(req2)).thenReturn("10.0.0.20");
        when(clientHostnameResolver.resolve("10.0.0.20"))
                .thenReturn(new ClientHostnameResolver.ResolvedHost("NB-02", 20L));

        registry.registerLogin(req1, auth);
        registry.registerLogin(req2, auth);

        List<ActiveSessionInfo> sessions = registry.listActiveSessions();
        assertThat(sessions).hasSize(2);
        assertThat(sessions).extracting(ActiveSessionInfo::ipAddress)
                .containsExactlyInAnyOrder("10.0.0.10", "10.0.0.20");
        assertThat(sessions).extracting(ActiveSessionInfo::hostname)
                .containsExactlyInAnyOrder("WS-01", "NB-02");
    }

    @Test
    void updatesActivityRemovesOnDestroyAndMigratesOnSessionIdChange() {
        Instant[] now = {t0};
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now[0];
            }
        };
        ActiveSessionRegistry registry = new ActiveSessionRegistry(clientIpResolver, clientHostnameResolver, mutableClock);

        MockHttpServletRequest req = requestWithSession("old-id");
        Authentication auth = auth("admin", UserRole.ADMIN);
        when(clientIpResolver.resolve(req)).thenReturn("10.0.0.10");
        when(clientHostnameResolver.resolve("10.0.0.10"))
                .thenReturn(ClientHostnameResolver.ResolvedHost.UNRESOLVED);

        registry.recordActivity(req, auth);
        now[0] = t0.plusSeconds(120);
        registry.recordActivity(req, auth);

        assertThat(registry.listActiveSessions()).hasSize(1);
        assertThat(registry.listActiveSessions().get(0).loggedInAt()).isEqualTo(t0);
        assertThat(registry.listActiveSessions().get(0).lastActivityAt()).isEqualTo(t0.plusSeconds(120));

        MockHttpSession rotatedSession = new MockHttpSession(null, "new-id");
        registry.onSessionIdChanged(new HttpSessionIdChangedEvent(rotatedSession, "old-id"));
        assertThat(registry.listActiveSessions()).hasSize(1);
        assertThat(registry.listActiveSessions().get(0).sessionId()).isEqualTo("new-id");

        MockHttpSession destroyedSession = new MockHttpSession(null, "new-id");
        registry.onSessionDestroyed(new HttpSessionDestroyedEvent(destroyedSession));
        assertThat(registry.listActiveSessions()).isEmpty();
    }

    @Test
    void removesSessionExplicitlyAndIgnoresInvalidInputs() {
        Clock clock = Clock.fixed(t0, ZoneOffset.UTC);
        ActiveSessionRegistry registry = new ActiveSessionRegistry(clientIpResolver, clientHostnameResolver, clock);

        registry.registerLogin(new MockHttpServletRequest(), auth("admin", UserRole.ADMIN));
        registry.recordActivity(null, null);
        registry.removeSession(null);
        registry.onSessionDestroyed(null);
        registry.onSessionIdChanged(null);
        assertThat(registry.listActiveSessions()).isEmpty();

        MockHttpServletRequest req = requestWithSession("sess-logout");
        when(clientIpResolver.resolve(req)).thenReturn("127.0.0.1");
        when(clientHostnameResolver.resolve("127.0.0.1"))
                .thenReturn(ClientHostnameResolver.ResolvedHost.UNRESOLVED);

        registry.registerLogin(req, auth("admin", UserRole.ADMIN));
        assertThat(registry.listActiveSessions()).hasSize(1);
        registry.removeSession("sess-logout");
        assertThat(registry.listActiveSessions()).isEmpty();
    }

    private MockHttpServletRequest requestWithSession(String sessionId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(new MockHttpSession(null, sessionId));
        return request;
    }

    private Authentication auth(String username, UserRole role) {
        AppUser user = new AppUser(username, "hash", role, false, true, t0);
        ParkPulseUserDetails details = new ParkPulseUserDetails(user);
        return new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
    }
}
