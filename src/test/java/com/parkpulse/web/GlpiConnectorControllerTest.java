package com.parkpulse.web;

import static org.mockito.ArgumentMatchers.any;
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
import com.parkpulse.integration.glpi.GlpiConnectionTestResult;
import com.parkpulse.integration.glpi.GlpiConnectionTester;
import com.parkpulse.security.ParkPulseUserDetails;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class GlpiConnectorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GlpiConnectionTester connectionTester;

    private static ParkPulseUserDetails adminPrincipal() {
        AppUser admin = new AppUser("admin", "{noop}secret", UserRole.ADMIN, false, true, Instant.now());
        return new ParkPulseUserDetails(admin);
    }

    @Test
    void shouldRenderGlpiConfigPage() throws Exception {
        mockMvc.perform(get("/settings/connectors/glpi").with(user(adminPrincipal())))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-glpi"))
                .andExpect(model().attributeExists("form", "hasSavedTokens"));
    }

    @Test
    void shouldSaveGlpiConfigAndRedirect() throws Exception {
        mockMvc.perform(post("/settings/connectors/glpi")
                        .with(user(adminPrincipal()))
                        .with(csrf())
                        .param("enabled", "true")
                        .param("baseUrl", "https://glpi.corp.local/apirest.php/")
                        .param("appToken", "app-secret")
                        .param("userToken", "user-secret")
                        .param("pageSize", "150")
                        .param("connectTimeoutMs", "3000")
                        .param("readTimeoutMs", "10000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors/glpi"));
    }

    @Test
    void shouldReturnFormWithErrorsWhenBaseUrlIsBlank() throws Exception {
        mockMvc.perform(post("/settings/connectors/glpi")
                        .with(user(adminPrincipal()))
                        .with(csrf())
                        .param("enabled", "true")
                        .param("baseUrl", " ")
                        .param("pageSize", "200")
                        .param("connectTimeoutMs", "5000")
                        .param("readTimeoutMs", "15000"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-glpi"))
                .andExpect(model().attributeHasFieldErrors("form", "baseUrl"));
    }

    @Test
    void shouldTestGlpiConnectionViaHtmx() throws Exception {
        when(connectionTester.testConnection(any()))
                .thenReturn(GlpiConnectionTestResult.ok(3, 42L));

        mockMvc.perform(post("/settings/connectors/glpi/test")
                        .with(user(adminPrincipal()))
                        .with(csrf())
                        .param("apiVersion", "V2")
                        .param("baseUrl", "https://suporte.lupatech.com.br/api.php/v2.3")
                        .param("oauthClientId", "cid")
                        .param("oauthClientSecret", "csec")
                        .param("oauthScope", "api"))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/glpi-test-result :: result"))
                .andExpect(model().attributeExists("testResult"));
    }
}