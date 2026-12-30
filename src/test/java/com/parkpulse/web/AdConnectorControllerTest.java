package com.parkpulse.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.integration.ad.AdConnectionTestResult;
import com.parkpulse.integration.ad.AdLdapClient;
import com.parkpulse.service.AdConnectorConfigService;
import java.util.Optional;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdConnectorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdConnectorConfigService configService;

    @MockitoBean
    private AdLdapClient ldapClient;

    @Test
    void adminShouldViewConfigPage() throws Exception {
        when(configService.getForm()).thenReturn(new AdConnectorForm());
        when(configService.hasSavedPassword()).thenReturn(true);

        mockMvc.perform(get("/settings/connectors/ad").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-ad"))
                .andExpect(model().attribute("hasSavedPassword", true));
    }

    @Test
    void viewerShouldReceiveForbiddenOnSettingsPage() throws Exception {
        mockMvc.perform(get("/settings/connectors/ad").with(user("viewer").roles("VIEWER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminShouldSaveValidConfigAndRedirect() throws Exception {
        mockMvc.perform(post("/settings/connectors/ad")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf())
                        .param("enabled", "true")
                        .param("ldapUrl", "ldaps://dc01.corp.local:636")
                        .param("baseDn", "OU=Computers,DC=corp,DC=local")
                        .param("bindDn", "CN=svc,DC=corp,DC=local")
                        .param("bindPassword", "Secret123!")
                        .param("searchFilter", "(objectClass=computer)")
                        .param("connectionTimeoutMs", "5000")
                        .param("readTimeoutMs", "15000")
                        .param("pageSize", "500"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors/ad"))
                .andExpect(flash().attribute("saved", true));

        verify(configService).save(any(AdConnectorForm.class));
    }

    @Test
    void adminShouldSeeValidationErrorsWhenRequiredFieldsAreBlank() throws Exception {
        when(configService.hasSavedPassword()).thenReturn(false);

        mockMvc.perform(post("/settings/connectors/ad")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf())
                        .param("ldapUrl", "")
                        .param("baseDn", "")
                        .param("bindDn", "")
                        .param("searchFilter", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-ad"))
                .andExpect(model().attributeHasFieldErrors("form", "ldapUrl", "baseDn", "bindDn", "searchFilter"));
    }

    @Test
    void htmxTestEndpointShouldReturnFragmentWithConnectionResult() throws Exception {
        AdConnectionSettings settings = new AdConnectionSettings(
                "ldap://dc01.corp.local:389", "DC=corp,DC=local", "CN=svc", "pass",
                "(objectClass=computer)", 5000, 15000, 500);
        when(configService.resolveSavedSettingsForTest()).thenReturn(Optional.of(settings));
        when(ldapClient.testConnection(settings)).thenReturn(AdConnectionTestResult.ok(42, 18));

        mockMvc.perform(post("/settings/connectors/ad/test")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/ad-test-result :: result"))
                .andExpect(content().string(Matchers.containsString("Conexão estabelecida com sucesso.")))
                .andExpect(content().string(Matchers.containsString("42")));
    }

    @Test
    void htmxTestEndpointShouldReturnFailureWhenConfigNotSaved() throws Exception {
        when(configService.resolveSavedSettingsForTest()).thenReturn(Optional.empty());

        mockMvc.perform(post("/settings/connectors/ad/test")
                        .with(user("admin").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/ad-test-result :: result"))
                .andExpect(content().string(Matchers.containsString("Salve a configuração")));
    }
}
