package com.parkpulse.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.integration.meshcentral.MeshCentralConnectionTestResult;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import com.parkpulse.service.MeshCentralConnectorConfigService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MeshCentralConnectorController.class)
@Import(SecurityConfig.class)
class MeshCentralConnectorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MeshCentralConnectorConfigService configService;

    @Test
    void shouldRenderConfigPageForAdmin() throws Exception {
        MeshCentralConnectorForm form = new MeshCentralConnectorForm();
        form.setUrl("wss://mesh.corp.local/control.ashx");
        when(configService.getForm()).thenReturn(form);

        mockMvc.perform(get("/settings/connectors/meshcentral").with(user(admin())))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-meshcentral"))
                .andExpect(content().string(containsString("MeshCentral (WebSocket)")));
    }

    @Test
    void shouldSaveValidConfigAndRedirect() throws Exception {
        mockMvc.perform(post("/settings/connectors/meshcentral")
                        .with(user(admin()))
                        .with(csrf())
                        .param("enabled", "true")
                        .param("url", "wss://mesh.corp.local/control.ashx")
                        .param("authToken", "secret")
                        .param("connectTimeoutMs", "5000")
                        .param("readTimeoutMs", "15000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors/meshcentral"))
                .andExpect(flash().attribute("saved", true));

        verify(configService).save(any(MeshCentralConnectorForm.class));
    }

    @Test
    void shouldReturnFormOnValidationError() throws Exception {
        mockMvc.perform(post("/settings/connectors/meshcentral")
                        .with(user(admin()))
                        .with(csrf())
                        .param("url", "   ")
                        .param("connectTimeoutMs", "100"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-meshcentral"));
    }

    @Test
    void shouldReturnHtmxTestResultFragment() throws Exception {
        when(configService.testConnection(any()))
                .thenReturn(MeshCentralConnectionTestResult.ok("Conexão WebSocket estabelecida com sucesso.", 37));

        mockMvc.perform(post("/settings/connectors/meshcentral/test")
                        .with(user(admin()))
                        .with(csrf())
                        .param("url", "wss://mesh.corp.local/control.ashx"))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/meshcentral-test-result :: result"))
                .andExpect(content().string(containsString("37 ms")));
    }

    private static ParkPulseUserDetails admin() {
        return new ParkPulseUserDetails(new AppUser("admin", "{noop}secret", UserRole.ADMIN, false, true, Instant.now()));
    }
}
