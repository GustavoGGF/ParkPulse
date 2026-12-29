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

import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.security.ParkPulseUserDetailsService;
import com.parkpulse.service.CustomConnectorConfigService;
import com.parkpulse.service.CustomConnectorTestResult;
import com.parkpulse.service.CustomConnectorTestService;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CustomConnectorController.class)
class CustomConnectorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomConnectorConfigService configService;

    @MockitoBean
    private CustomConnectorTestService testService;

    @MockitoBean
    private ParkPulseUserDetailsService userDetailsService;

    @Test
    void shouldRenderNewFormAndProtocolFieldsFragment() throws Exception {
        mockMvc.perform(get("/settings/connectors/custom/new")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-custom-connector"))
                .andExpect(model().attribute("editMode", false));

        mockMvc.perform(get("/settings/connectors/custom/protocol-fields")
                        .param("protocol", "SQL")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/custom-connector-protocol-fields :: fields"));

        mockMvc.perform(get("/settings/connectors/custom/auth-fields")
                        .param("authType", "SESSION_LOGIN")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/custom-connector-auth-fields :: fields"));
    }

    @Test
    void shouldCreateAndTestCustomConnector() throws Exception {
        CustomConnectorConfig created = new CustomConnectorConfig("CROWDSTRIKE", Instant.now());
        Field idField = CustomConnectorConfig.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(created, 7L);
        when(configService.create(any(CustomConnectorForm.class))).thenReturn(created);
        when(configService.findFormById(7L)).thenReturn(Optional.of(new CustomConnectorForm()));
        when(testService.test(any(CustomConnectorForm.class)))
                .thenReturn(new CustomConnectorTestResult(true, "OK", 15L, 0, List.of(), null));

        mockMvc.perform(post("/settings/connectors/custom")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf())
                        .param("sourceKey", "CROWDSTRIKE")
                        .param("displayName", "CrowdStrike")
                        .param("protocol", "REST")
                        .param("authType", "BEARER_TOKEN"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors/custom/7"));

        mockMvc.perform(post("/settings/connectors/custom/test")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf())
                        .param("sourceKey", "CROWDSTRIKE")
                        .param("protocol", "REST"))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/custom-connector-test-result :: result"));
    }

    @Test
    void shouldHandleEditUpdateToggleDeleteAndErrors() throws Exception {
        CustomConnectorConfig cfg = new CustomConnectorConfig("CROWDSTRIKE", Instant.now());
        Field idField = CustomConnectorConfig.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(cfg, 7L);
        cfg.updateSettings("CrowdStrike", com.parkpulse.domain.CustomConnectorCategory.EDR_ANTIVIRUS, null, true,
                com.parkpulse.domain.CustomConnectorProtocol.REST, com.parkpulse.domain.CustomConnectorAuthType.NONE,
                null, 5000, 15000, false, "{}", "{}", "{}", null, false, true, true, true, true, true, Instant.now());

        when(configService.findFormById(7L)).thenReturn(Optional.of(new CustomConnectorForm()));
        when(configService.findFormById(99L)).thenReturn(Optional.empty());
        when(configService.hasSavedSecrets(7L)).thenReturn(true);
        when(configService.update(any(), any())).thenReturn(cfg);
        when(configService.toggleEnabled(7L)).thenReturn(cfg);

        mockMvc.perform(get("/settings/connectors/custom/7").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-custom-connector"));
        mockMvc.perform(get("/settings/connectors/custom/99").with(user("admin").roles("ADMIN")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors"));
        mockMvc.perform(post("/settings/connectors/custom/7")
                        .with(user("admin").roles("ADMIN")).with(csrf())
                        .param("sourceKey", "CROWDSTRIKE").param("displayName", "CrowdStrike"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors/custom/7"));
        mockMvc.perform(post("/settings/connectors/custom")
                        .with(user("admin").roles("ADMIN")).with(csrf())
                        .param("sourceKey", "x").param("displayName", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-custom-connector"));
        mockMvc.perform(post("/settings/connectors/custom/7/toggle")
                        .with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors"));
        mockMvc.perform(post("/settings/connectors/custom/7/delete")
                        .with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors"));
    }
}
