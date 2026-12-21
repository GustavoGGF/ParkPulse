package com.parkpulse.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.domain.UserRole;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import com.parkpulse.service.AdConnectorConfigService;
import com.parkpulse.service.DashboardSummary;
import com.parkpulse.service.DashboardSummaryService;
import com.parkpulse.service.SyncRunSummary;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DashboardController.class)
@Import(SecurityConfig.class)
class DashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardSummaryService dashboardSummaryService;

    @MockitoBean
    private AdConnectorConfigService adConnectorConfigService;

    @Test
    void unauthenticatedUserRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void authenticatedUserSeesEmptyDashboard() throws Exception {
        ParkPulseUserDetails details = new ParkPulseUserDetails(
                new AppUser("admin", "hash", UserRole.ADMIN, false, true, Instant.now()));
        DashboardSummary empty = new DashboardSummary(
                0L, Map.of(), 0L, 0L, Map.of(), Optional.empty());
        when(dashboardSummaryService.getSummary()).thenReturn(empty);
        when(adConnectorConfigService.getForm()).thenReturn(new AdConnectorForm());

        mockMvc.perform(get("/").with(user(details)))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/dashboard"))
                .andExpect(model().attribute("username", "admin"))
                .andExpect(model().attribute("role", "ADMIN"))
                .andExpect(model().attribute("appVersion", "dev"))
                .andExpect(model().attribute("adPrimaryReady", false))
                .andExpect(content().string(containsString("vdev")))
                .andExpect(content().string(containsString("Active Directory")))
                .andExpect(content().string(containsString("Nenhuma sincronização executada até o momento.")));
    }

    @Test
    void authenticatedUserSeesPopulatedDashboard() throws Exception {
        ParkPulseUserDetails details = new ParkPulseUserDetails(
                new AppUser("operator", "hash", UserRole.VIEWER, false, true, Instant.now()));
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        SyncRunSummary lastRun = new SyncRunSummary(
                SourceType.GLPI, SyncStatus.SUCCESS, now.minusSeconds(60), now, 42, 0, null);
        DashboardSummary populated = new DashboardSummary(
                42L,
                Map.of(
                        InactivityBand.ACTIVE, 30L,
                        InactivityBand.WARNING, 6L,
                        InactivityBand.INACTIVE, 4L,
                        InactivityBand.CRITICAL, 2L),
                5L,
                7L,
                Map.of(
                        DivergenceType.IN_AD_MISSING_GLPI, 3L,
                        DivergenceType.MISSING_MESHCENTRAL_AGENT, 4L),
                Optional.of(lastRun));
        AdConnectorForm adForm = new AdConnectorForm();
        adForm.setEnabled(true);
        adForm.setLdapUrl("ldap://dc01.corp.local:389");
        when(adConnectorConfigService.getForm()).thenReturn(adForm);
        when(dashboardSummaryService.getSummary()).thenReturn(populated);

        mockMvc.perform(get("/").with(user(details)))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/dashboard"))
                .andExpect(model().attribute("username", "operator"))
                .andExpect(model().attribute("role", "VIEWER"))
                .andExpect(model().attribute("adPrimaryReady", true))
                .andExpect(content().string(containsString("42")))
                .andExpect(content().string(containsString("GLPI")))
                .andExpect(content().string(containsString("SUCCESS")));
    }
}
