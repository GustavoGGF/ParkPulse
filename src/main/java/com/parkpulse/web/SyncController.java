package com.parkpulse.web;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.integration.orchestration.SyncExecutionGuard;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceRegistry;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.AdConnectorConfigService;
import com.parkpulse.service.SyncRunService;
import com.parkpulse.service.SyncRunSummary;
import java.util.List;
import java.util.Map;
import org.apache.camel.ProducerTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Controlador MVC para disparo manual de sincronizações via Camel e histórico de execuções. */
@Controller
@RequestMapping("/sync")
public class SyncController {

    private final ProducerTemplate producerTemplate;
    private final SyncRunService syncRunService;
    private final AdConnectorConfigService adConnectorConfigService;
    private final SyncExecutionGuard syncExecutionGuard;
    private final SyncSourceRegistry syncSourceRegistry;

    public SyncController(
            ProducerTemplate producerTemplate,
            SyncRunService syncRunService,
            AdConnectorConfigService adConnectorConfigService,
            SyncExecutionGuard syncExecutionGuard,
            SyncSourceRegistry syncSourceRegistry) {
        this.producerTemplate = producerTemplate;
        this.syncRunService = syncRunService;
        this.adConnectorConfigService = adConnectorConfigService;
        this.syncExecutionGuard = syncExecutionGuard;
        this.syncSourceRegistry = syncSourceRegistry;
    }

    /** Exibe a página de disparo manual e histórico recente de {@code SyncRun}. */
    @GetMapping
    public String syncPage(@AuthenticationPrincipal ParkPulseUserDetails userDetails, Model model) {
        List<SyncRunSummary> syncRuns = syncRunService.findRecentRuns();
        AdConnectorForm adForm = adConnectorConfigService.getForm();
        boolean adPrimaryReady = adForm != null
                && adForm.isEnabled()
                && adForm.getLdapUrl() != null
                && !adForm.getLdapUrl().isBlank();
        model.addAttribute("username", userDetails.getUsername());
        model.addAttribute("role", userDetails.getRole().name());
        model.addAttribute("activeNav", "sync");
        model.addAttribute("syncRuns", syncRuns);
        model.addAttribute("pollingActive", syncExecutionGuard.isRunning() || hasRunningSync(syncRuns));
        model.addAttribute("adPrimaryReady", adPrimaryReady);
        return "pages/sync";
    }

    /** Dispara a rota {@code direct:sync-all} de forma assíncrona e retorna o fragmento HTMX atualizado. */
    @PostMapping("/trigger")
    public String triggerSync(Model model) {
        boolean success;
        String message;
        if (syncExecutionGuard.isRunning()) {
            success = true;
            message = "Uma sincronização já está em andamento. Aguarde a conclusão.";
        } else {
            List<String> activeSourceKeys = syncSourceRegistry.resolveActiveSourceKeys();
            Map<String, Long> preCreatedRunIds = syncRunService.startRunsByKeys(activeSourceKeys);
            try {
                producerTemplate.asyncRequestBodyAndHeader(
                        SyncOrchestratorRoute.DIRECT_SYNC_ALL,
                        null,
                        SyncOrchestratorRoute.HEADER_PRECREATED_RUN_IDS,
                        preCreatedRunIds);
                success = true;
                message = "Sincronização iniciada em segundo plano. O histórico será atualizado automaticamente.";
            } catch (RuntimeException ex) {
                success = false;
                String detail = ex.getMessage() != null && !ex.getMessage().isBlank()
                        ? ex.getMessage()
                        : ex.getClass().getSimpleName();
                for (Long runId : preCreatedRunIds.values()) {
                    if (runId != null) {
                        syncRunService.finishRun(runId, 0, 1, detail);
                    }
                }
                message = "Falha ao disparar sincronização: " + detail;
            }
        }

        List<SyncRunSummary> syncRuns = syncRunService.findRecentRuns();
        model.addAttribute("syncRuns", syncRuns);
        model.addAttribute("feedbackSuccess", success);
        model.addAttribute("feedbackMessage", message);
        model.addAttribute("pollingActive", success || syncExecutionGuard.isRunning() || hasRunningSync(syncRuns));
        return "fragments/sync-panel :: panel";
    }

    /** Retorna o fragmento HTMX com o histórico atualizado de execuções de sincronização. */
    @GetMapping("/history")
    public String syncHistory(Model model) {
        List<SyncRunSummary> syncRuns = syncRunService.findRecentRuns();
        model.addAttribute("syncRuns", syncRuns);
        model.addAttribute("pollingActive", syncExecutionGuard.isRunning() || hasRunningSync(syncRuns));
        return "fragments/sync-panel :: panel";
    }

    private boolean hasRunningSync(List<SyncRunSummary> syncRuns) {
        return syncRuns.stream().anyMatch(run -> run.status() == SyncStatus.RUNNING);
    }
}
