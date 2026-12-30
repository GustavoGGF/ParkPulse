package com.parkpulse.web;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.integration.dns.DnsConnectionTestResult;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import com.parkpulse.service.DnsConnectorConfigService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(DnsConnectorController.class)
@Import(SecurityConfig.class)
class DnsConnectorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DnsConnectorConfigService configService;

    @Test
    void showConfigRendersDnsSettingsPage() throws Exception {
        when(configService.getForm()).thenReturn(new DnsConnectorForm());

        mockMvc.perform(get("/settings/connectors/dns").with(user(admin())))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-dns"))
                .andExpect(content().string(containsString("DNS Corporativo")));
    }

    @Test
    void saveConfigRedirectsWhenValid() throws Exception {
        mockMvc.perform(post("/settings/connectors/dns")
                        .with(user(admin()))
                        .with(csrf())
                        .param("enabled", "true")
                        .param("server", "192.168.1.10")
                        .param("port", "53")
                        .param("timeoutMs", "3000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors/dns"));

        verify(configService).save(any(DnsConnectorForm.class));
    }

    @Test
    void saveConfigReturnsFormOnValidationError() throws Exception {
        mockMvc.perform(post("/settings/connectors/dns")
                        .with(user(admin()))
                        .with(csrf())
                        .param("server", "")
                        .param("port", "53")
                        .param("timeoutMs", "3000"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-dns"));
    }

    @Test
    void saveConfigReturnsFormWhenServerIsInvalidUrl() throws Exception {
        mockMvc.perform(post("/settings/connectors/dns")
                        .with(user(admin()))
                        .with(csrf())
                        .param("server", "http://169.254.169.254/latest")
                        .param("port", "53")
                        .param("timeoutMs", "3000"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-dns"));

        verify(configService, never()).save(any(DnsConnectorForm.class));
    }

    @Test
    void testConnectionReturnsHtmxFragment() throws Exception {
        when(configService.testSavedConnection())
                .thenReturn(new DnsConnectionTestResult(true, "Conexão validada"));

        mockMvc.perform(post("/settings/connectors/dns/test")
                        .with(user(admin()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/dns-test-result :: result"))
                .andExpect(content().string(containsString("Conexão validada")));
    }

    private static ParkPulseUserDetails admin() {
        AppUser user = new AppUser("admin", "{noop}secret", UserRole.ADMIN, false, true, Instant.now());
        return new ParkPulseUserDetails(user);
    }
}
