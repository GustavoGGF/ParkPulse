package com.parkpulse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.repository.AppUserRepository;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthenticationFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void firstLoginForcesPasswordChangeBeforeAccessingDashboard() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/login")
                        .with(csrf())
                        .param("username", "admin")
                        .param("password", "admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        mockMvc.perform(get("/").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/change-password"));

        mockMvc.perform(post("/change-password")
                        .session(session)
                        .with(csrf())
                        .param("currentPassword", "admin")
                        .param("newPassword", "ParkPulse@2026")
                        .param("confirmPassword", "ParkPulse@2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));

        AppUser updatedAdmin = userRepository.findByUsernameIgnoreCase("admin").orElseThrow();
        assertThat(updatedAdmin.isMustChangePassword()).isFalse();

        mockMvc.perform(get("/").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void loginRedirectsBackToOriginalProtectedUrlWithQueryParams() throws Exception {
        ensureRedirectUser();

        MvcResult unauthenticatedResult = mockMvc.perform(get("/machines/57?tab=ad"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://localhost/login"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) unauthenticatedResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        mockMvc.perform(post("/login")
                        .session(session)
                        .with(csrf())
                        .param("username", "redirect-user")
                        .param("password", "ParkPulse@2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/machines/57?tab=ad"));
    }

    @Test
    void loginDoesNotRedirectBackToHtmxFragmentRequest() throws Exception {
        ensureRedirectUser();

        MvcResult unauthenticatedResult = mockMvc.perform(get("/machines/57")
                        .header("HX-Request", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://localhost/login"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) unauthenticatedResult.getRequest().getSession(false);

        mockMvc.perform(session != null
                        ? post("/login").session(session).with(csrf()).param("username", "redirect-user").param("password", "ParkPulse@2026")
                        : post("/login").with(csrf()).param("username", "redirect-user").param("password", "ParkPulse@2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    private void ensureRedirectUser() {
        if (userRepository.findByUsernameIgnoreCase("redirect-user").isEmpty()) {
            userRepository.save(new AppUser(
                    "redirect-user",
                    passwordEncoder.encode("ParkPulse@2026"),
                    UserRole.ADMIN,
                    false,
                    true,
                    Instant.now()));
        }
    }
}
