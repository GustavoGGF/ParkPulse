package com.parkpulse.web;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.security.ActiveSessionInfo;
import com.parkpulse.security.ActiveSessionRegistry;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(SessionSettingsController.class)
@Import({SecurityConfig.class, SessionSettingsControllerTest.ClockTestConfig.class})
class SessionSettingsControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-29T13:30:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ActiveSessionRegistry activeSessionRegistry;

    static class ClockTestConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Test
    void adminSeesMultipleSessionsWithIpHostnameAndCurrentBadge() throws Exception {
        MockHttpSession currentSession = new MockHttpSession(null, "sess-1");
        when(activeSessionRegistry.listActiveSessions()).thenReturn(List.of(
                new ActiveSessionInfo("sess-1", "admin", UserRole.ADMIN, "10.0.0.10", "WS-ADMIN-01", 42L, NOW.minusSeconds(600), NOW),
                new ActiveSessionInfo("sess-2", "admin", UserRole.ADMIN, "10.0.0.25", null, null, NOW.minusSeconds(300), NOW.minusSeconds(60))));

        mockMvc.perform(get("/settings/sessions")
                        .session(currentSession)
                        .with(user(principal("admin", UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-sessions"))
                .andExpect(content().string(containsString("Sessões Ativas")))
                .andExpect(content().string(containsString("10.0.0.10")))
                .andExpect(content().string(containsString("10.0.0.25")))
                .andExpect(content().string(containsString("WS-ADMIN-01")))
                .andExpect(content().string(containsString("/machines/42")))
                .andExpect(content().string(containsString("Sessão atual")))
                .andExpect(content().string(containsString("Não resolvido")));
    }

    @Test
    void htmxTableEndpointReturnsFragment() throws Exception {
        when(activeSessionRegistry.listActiveSessions()).thenReturn(List.of());

        mockMvc.perform(get("/settings/sessions/table")
                        .with(user(principal("admin", UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/active-sessions-table :: table"))
                .andExpect(content().string(containsString("Nenhuma sessão ativa registrada no momento.")));
    }

    @Test
    void viewerIsForbiddenAndAnonymousIsRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/settings/sessions")
                        .with(user(principal("viewer", UserRole.VIEWER))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/settings/sessions"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://localhost/login"));
    }

    private ParkPulseUserDetails principal(String username, UserRole role) {
        return new ParkPulseUserDetails(new AppUser(username, "hash", role, false, true, NOW));
    }
}
