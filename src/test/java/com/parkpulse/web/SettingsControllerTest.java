package com.parkpulse.web;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import com.parkpulse.service.AdConnectorConfigService;
import com.parkpulse.service.DnsConnectorConfigService;
import com.parkpulse.service.GlpiConnectorConfigService;
import com.parkpulse.service.MeshCentralConnectorConfigService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(SettingsController.class)
@Import(SecurityConfig.class)
class SettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdConnectorConfigService configService;

    @MockitoBean
    private GlpiConnectorConfigService glpiConfigService;

    @MockitoBean
    private DnsConnectorConfigService dnsConfigService;

    @MockitoBean
    private MeshCentralConnectorConfigService meshCentralConfigService;

    @Test
    void settingsRootRedirectsToConnectors() throws Exception {
        mockMvc.perform(get("/settings").with(user(principal("admin", UserRole.ADMIN))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connectors"));
    }

    @Test
    void connectorsPageShowsActiveAdCardForAdmin() throws Exception {
        AdConnectorForm form = new AdConnectorForm();
        form.setEnabled(true);
        form.setLdapUrl("ldap://dc01.corp.local:389");
        when(configService.getForm()).thenReturn(form);
        when(glpiConfigService.getForm()).thenReturn(new GlpiConnectorForm());
        when(dnsConfigService.getForm()).thenReturn(new DnsConnectorForm());
        when(meshCentralConfigService.getForm()).thenReturn(new MeshCentralConnectorForm());

        mockMvc.perform(get("/settings/connectors").with(user(principal("admin", UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-connectors"))
                .andExpect(content().string(containsString("Active Directory (LDAP)")))
                .andExpect(content().string(containsString("Ativo")))
                .andExpect(content().string(containsString("/settings/connectors/ad")))
                .andExpect(content().string(not(containsString("Antivírus"))))
                .andExpect(content().string(not(containsString("Em breve"))))
                .andExpect(content().string(not(containsString("Inatividade"))))
                .andExpect(content().string(not(containsString("Usuários"))));
    }

    @Test
    void connectorsPageShowsUnconfiguredBadgeWhenUrlIsBlank() throws Exception {
        when(configService.getForm()).thenReturn(new AdConnectorForm());
        when(glpiConfigService.getForm()).thenReturn(new GlpiConnectorForm());
        when(dnsConfigService.getForm()).thenReturn(new DnsConnectorForm());
        when(meshCentralConfigService.getForm()).thenReturn(new MeshCentralConnectorForm());

        mockMvc.perform(get("/settings/connectors").with(user(principal("admin", UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Não configurado")));
    }

    @Test
    void connectorsPageForbidsNonAdminUser() throws Exception {
        mockMvc.perform(get("/settings/connectors").with(user(principal("viewer", UserRole.VIEWER))))
                .andExpect(status().isForbidden());
    }

    private static ParkPulseUserDetails principal(String username, UserRole role) {
        AppUser user = new AppUser(username, "{noop}secret", role, false, true, Instant.now());
        return new ParkPulseUserDetails(user);
    }
}