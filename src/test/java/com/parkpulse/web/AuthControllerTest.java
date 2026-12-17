package com.parkpulse.web;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import com.parkpulse.service.PasswordChangeException;
import com.parkpulse.service.PasswordChangeService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PasswordChangeService passwordChangeService;

    @Test
    void loginPageRendersForAnonymousUser() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/login"));
    }

    @Test
    void loginPageRedirectsAuthenticatedUserToHome() throws Exception {
        mockMvc.perform(get("/login").with(user(userDetails(false))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void changePasswordPageRendersForAuthenticatedUser() throws Exception {
        ParkPulseUserDetails details = userDetails(true);
        mockMvc.perform(get("/change-password").with(user(details)))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/change-password"))
                .andExpect(model().attribute("mustChangePassword", true));
    }

    @Test
    void changePasswordPageSetsFlagFalseWhenNotRequired() throws Exception {
        ParkPulseUserDetails details = userDetails(false);
        mockMvc.perform(get("/change-password").with(user(details)))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/change-password"))
                .andExpect(model().attribute("mustChangePassword", false));
    }

    @Test
    void submitChangePasswordRedirectsOnSuccess() throws Exception {
        ParkPulseUserDetails details = userDetails(true);
        AppUser updated = new AppUser("admin", "newHash", UserRole.ADMIN, false, true, Instant.now());
        when(passwordChangeService.changePassword("admin", "admin", "NewStrongPass1", "NewStrongPass1"))
                .thenReturn(updated);

        mockMvc.perform(post("/change-password")
                        .with(user(details))
                        .with(csrf())
                        .param("currentPassword", "admin")
                        .param("newPassword", "NewStrongPass1")
                        .param("confirmPassword", "NewStrongPass1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void submitChangePasswordReturnsFormOnValidationError() throws Exception {
        ParkPulseUserDetails details = userDetails(true);
        when(passwordChangeService.changePassword("admin", "wrong", "NewStrongPass1", "NewStrongPass1"))
                .thenThrow(new PasswordChangeException("Senha atual incorreta."));

        mockMvc.perform(post("/change-password")
                        .with(user(details))
                        .with(csrf())
                        .param("currentPassword", "wrong")
                        .param("newPassword", "NewStrongPass1")
                        .param("confirmPassword", "NewStrongPass1"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/change-password"))
                .andExpect(model().attributeExists("errorMessage"));
    }

    private ParkPulseUserDetails userDetails(boolean mustChangePassword) {
        return new ParkPulseUserDetails(
                new AppUser("admin", "hash", UserRole.ADMIN, mustChangePassword, true, Instant.now()));
    }
}