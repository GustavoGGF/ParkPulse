package com.parkpulse.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.domain.UserRole;
import com.parkpulse.integration.orchestration.SyncExecutionGuard;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceRegistry;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import com.parkpulse.service.AdConnectorConfigService;
import com.parkpulse.service.SyncRunService;
import com.parkpulse.service.SyncRunSummary;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.camel.ProducerTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SyncController.class)
@Import(SecurityConfig.class)
class SyncControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProducerTemplate producerTemplate;

    @MockitoBean
    private SyncRunService syncRunService;

    @MockitoBean
    private AdConnectorConfigService adConnectorConfigService;

    @MockitoBean
    private SyncExecutionGuard syncExecutionGuard;

    @MockitoBean
    private SyncSourceRegistry syncSourceRegistry;

    private ParkPulseUserDetails admin() {
        return new ParkPulseUserDetails(
                new AppUser("admin", "hash", UserRole.ADMIN, false, true, Instant.now()));
    }

    private ParkPulseUserDetails viewer() {
        return new ParkPulseUserDetails(
                new AppUser("viewer", "hash", UserRole.VIEWER, false, true, Instant.now()));
    }

    @Test
    void unauthenticatedRequestsRedirectToLogin() throws Exception {
        mockMvc.perform(get("/sync"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(post("/sync/trigger").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void viewerIsForbiddenFromSyncEndpoints() throws Exception {
        mockMvc.perform(get("/sync").with(user(viewer())))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/sync/history").with(user(viewer())))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/sync/trigger").with(user(viewer())).with(csrf()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(producerTemplate);
    }

    @Test
    void triggerWithoutCsrfIsForbidden() throws Exception {
        mockMvc.perform(post("/sync/trigger").with(user(admin())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(producerTemplate);
    }

    @Test
    void adminSeesEmptySyncPage() throws Exception {
        when(syncRunService.findRecentRuns()).thenReturn(List.of());
        when(adConnectorConfigService.getForm()).thenReturn(new AdConnectorForm());

        mockMvc.perform(get("/sync").with(user(admin())))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/sync"))
                .andExpect(model().attribute("activeNav", "sync"))
                .andExpect(model().attribute("pollingActive", false))
                .andExpect(model().attribute("adPrimaryReady", false))
                .andExpect(content().string(containsString("Active Directory")))
                .andExpect(content().string(containsString("hx-disabled-elt=\"this\"")))
                .andExpect(content().string(containsString("Nenhuma sincronização registrada até o momento.")));
    }

    @Test
    void adminSeesPopulatedSyncHistoryWithPollingWhenRunning() throws Exception {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        SyncRunSummary partial = new SyncRunSummary(
                SourceType.AD, SyncStatus.PARTIAL_FAILURE, now.minusSeconds(120), now, 15, 2, "LDAP timeout");
        SyncRunSummary running = new SyncRunSummary(
                SourceType.GLPI, SyncStatus.RUNNING, now.minusSeconds(10), null, 0, 0, null);
        AdConnectorForm adForm = new AdConnectorForm();
        adForm.setEnabled(true);
        adForm.setLdapUrl("ldap://dc01.corp.local:389");
        when(adConnectorConfigService.getForm()).thenReturn(adForm);
        when(syncRunService.findRecentRuns()).thenReturn(List.of(running, partial));

        mockMvc.perform(get("/sync").with(user(admin())))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/sync"))
                .andExpect(model().attribute("pollingActive", true))
                .andExpect(model().attribute("adPrimaryReady", true))
                .andExpect(content().string(containsString("PARTIAL_FAILURE")))
                .andExpect(content().string(containsString("LDAP timeout")))
                .andExpect(content().string(containsString("hx-trigger=\"every 2s\"")));
    }

    @Test
    void adminTriggersAsyncSyncSuccessfully() throws Exception {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        List<String> activeSourceKeys = List.of("AD", "GLPI", "CROWDSTRIKE");
        Map<String, Long> preCreatedRunIds = new LinkedHashMap<>();
        preCreatedRunIds.put("AD", 10L);
        preCreatedRunIds.put("GLPI", 11L);
        preCreatedRunIds.put("CROWDSTRIKE", 12L);
        SyncRunSummary adRunning = new SyncRunSummary(
                SourceType.AD, SyncStatus.RUNNING, now, null, 0, 0, null);
        SyncRunSummary glpiRunning = new SyncRunSummary(
                SourceType.GLPI, SyncStatus.RUNNING, now, null, 0, 0, null);

        when(syncSourceRegistry.resolveActiveSourceKeys()).thenReturn(activeSourceKeys);
        when(syncRunService.startRunsByKeys(activeSourceKeys)).thenReturn(preCreatedRunIds);
        when(syncRunService.findRecentRuns()).thenReturn(List.of(adRunning, glpiRunning));

        mockMvc.perform(post("/sync/trigger").with(user(admin())).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/sync-panel :: panel"))
                .andExpect(model().attribute("feedbackSuccess", true))
                .andExpect(model().attribute("pollingActive", true))
                .andExpect(content().string(containsString("Sincronização iniciada em segundo plano")))
                .andExpect(content().string(containsString("RUNNING")))
                .andExpect(content().string(containsString("hx-trigger=\"every 2s\"")));

        verify(syncRunService).startRunsByKeys(activeSourceKeys);
        verify(producerTemplate).asyncRequestBodyAndHeader(
                SyncOrchestratorRoute.DIRECT_SYNC_ALL,
                null,
                SyncOrchestratorRoute.HEADER_PRECREATED_RUN_IDS,
                preCreatedRunIds);
    }

    @Test
    void adminSeesErrorFeedbackWhenTriggerFails() throws Exception {
        List<String> activeSourceKeys = List.of("AD");
        Map<String, Long> preCreatedRunIds = Map.of("AD", 21L);
        when(syncSourceRegistry.resolveActiveSourceKeys()).thenReturn(activeSourceKeys);
        when(syncRunService.startRunsByKeys(activeSourceKeys)).thenReturn(preCreatedRunIds);
        when(producerTemplate.asyncRequestBodyAndHeader(
                SyncOrchestratorRoute.DIRECT_SYNC_ALL,
                null,
                SyncOrchestratorRoute.HEADER_PRECREATED_RUN_IDS,
                preCreatedRunIds))
                .thenThrow(new IllegalStateException("Camel context unavailable"));
        when(syncRunService.findRecentRuns()).thenReturn(List.of());

        mockMvc.perform(post("/sync/trigger").with(user(admin())).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/sync-panel :: panel"))
                .andExpect(model().attribute("feedbackSuccess", false))
                .andExpect(model().attribute("pollingActive", false))
                .andExpect(content().string(containsString("Falha ao disparar sincronização: Camel context unavailable")));

        verify(syncRunService).finishRun(21L, 0, 1, "Camel context unavailable");
    }

    @Test
    void adminLoadsSyncHistoryFragment() throws Exception {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        SyncRunSummary completed = new SyncRunSummary(
                SourceType.MESHCENTRAL, SyncStatus.SUCCESS, now.minusSeconds(30), now, 8, 0, null);
        when(syncRunService.findRecentRuns()).thenReturn(List.of(completed));

        mockMvc.perform(get("/sync/history").with(user(admin())))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/sync-panel :: panel"))
                .andExpect(model().attribute("pollingActive", false))
                .andExpect(content().string(containsString("MESHCENTRAL")))
                .andExpect(content().string(containsString("SUCCESS")));
    }

    @Test
    void adminSeesAlreadyRunningFeedbackWhenSyncIsInProgress() throws Exception {
        when(syncExecutionGuard.isRunning()).thenReturn(true);
        when(syncRunService.findRecentRuns()).thenReturn(List.of());

        mockMvc.perform(post("/sync/trigger").with(user(admin())).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/sync-panel :: panel"))
                .andExpect(model().attribute("feedbackSuccess", true))
                .andExpect(model().attribute("pollingActive", true))
                .andExpect(content().string(containsString("Uma sincronização já está em andamento. Aguarde a conclusão.")));

        verifyNoInteractions(producerTemplate);
    }

    @Test
    void adminHistoryPollsWhileGuardReportsRunning() throws Exception {
        when(syncExecutionGuard.isRunning()).thenReturn(true);
        when(syncRunService.findRecentRuns()).thenReturn(List.of());

        mockMvc.perform(get("/sync/history").with(user(admin())))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/sync-panel :: panel"))
                .andExpect(model().attribute("pollingActive", true))
                .andExpect(content().string(containsString("hx-trigger=\"every 2s\"")));
    }
}
