package com.parkpulse.web;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceType;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.CustomConnectorConfigService;
import com.parkpulse.service.DivergenceFilter;
import com.parkpulse.service.DivergencePage;
import com.parkpulse.service.DivergenceQueryService;
import com.parkpulse.service.DnsDuplicateIpResolutionResult;
import com.parkpulse.service.DnsDuplicateIpResolutionService;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Controlador MVC para listagem interativa e filtrada de divergências via HTMX. */
@Controller
public class DivergenceController {

    private final DivergenceQueryService divergenceQueryService;
    private final CustomConnectorConfigService customConnectorConfigService;
    private final DnsDuplicateIpResolutionService dnsDuplicateIpResolutionService;

    public DivergenceController(DivergenceQueryService divergenceQueryService) {
        this.divergenceQueryService = divergenceQueryService;
        this.customConnectorConfigService = null;
        this.dnsDuplicateIpResolutionService = null;
    }

    public DivergenceController(
            DivergenceQueryService divergenceQueryService,
            CustomConnectorConfigService customConnectorConfigService,
            DnsDuplicateIpResolutionService dnsDuplicateIpResolutionService) {
        this.divergenceQueryService = divergenceQueryService;
        this.customConnectorConfigService = customConnectorConfigService;
        this.dnsDuplicateIpResolutionService = dnsDuplicateIpResolutionService;
    }

    @Autowired
    public DivergenceController(
            DivergenceQueryService divergenceQueryService,
            ObjectProvider<CustomConnectorConfigService> customConnectorConfigServiceProvider,
            ObjectProvider<DnsDuplicateIpResolutionService> dnsDuplicateIpResolutionServiceProvider) {
        this.divergenceQueryService = divergenceQueryService;
        this.customConnectorConfigService = customConnectorConfigServiceProvider.getIfAvailable();
        this.dnsDuplicateIpResolutionService = dnsDuplicateIpResolutionServiceProvider.getIfAvailable();
    }

    /** Exibe a página dedicada de divergências com filtros e tabela inicial. */
    @GetMapping("/divergences")
    public String divergences(
            @AuthenticationPrincipal ParkPulseUserDetails userDetails,
            @RequestParam(required = false) InactivityBand inactivityBand,
            @RequestParam(required = false) DivergenceType divergenceType,
            @RequestParam(required = false) SourceType sourceType,
            @RequestParam(required = false) String sourceKey,
            @RequestParam(required = false) String hostname,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        model.addAttribute("username", userDetails.getUsername());
        model.addAttribute("role", userDetails.getRole().name());
        model.addAttribute("activeNav", "divergences");
        model.addAttribute("inactivityBands", InactivityBand.values());
        model.addAttribute("divergenceTypes", DivergenceType.values());
        model.addAttribute("sourceTypes", SourceType.values());
        model.addAttribute("customConnectors",
                customConnectorConfigService != null ? customConnectorConfigService.findAll() : List.of());
        model.addAttribute("dnsWinrmAvailable",
                dnsDuplicateIpResolutionService != null && dnsDuplicateIpResolutionService.isWinRmAvailable());
        populateTableModel(inactivityBand, divergenceType, sourceType, sourceKey, hostname, page, size, model);
        return "pages/divergences";
    }

    /** Executa a resolução global de IPs duplicados no DNS e retorna a tabela atualizada com feedback. */
    @PostMapping("/divergences/actions/resolve-duplicate-dns-ips")
    public String resolveDuplicateDnsIps(
            @RequestParam(required = false) InactivityBand inactivityBand,
            @RequestParam(required = false) DivergenceType divergenceType,
            @RequestParam(required = false) SourceType sourceType,
            @RequestParam(required = false) String sourceKey,
            @RequestParam(required = false) String hostname,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        DnsDuplicateIpResolutionResult actionResult = dnsDuplicateIpResolutionService != null
                ? dnsDuplicateIpResolutionService.resolveAllDuplicateIps()
                : DnsDuplicateIpResolutionResult.winrmNotConfigured();
        model.addAttribute("actionResult", actionResult);
        populateTableModel(inactivityBand, divergenceType, sourceType, sourceKey, hostname, page, size, model);
        return "fragments/divergence-table :: table";
    }

    /** Retorna o fragmento HTMX da tabela de divergências paginada e filtrada. */
    @GetMapping("/divergences/table")
    public String divergencesTable(
            @RequestParam(required = false) InactivityBand inactivityBand,
            @RequestParam(required = false) DivergenceType divergenceType,
            @RequestParam(required = false) SourceType sourceType,
            @RequestParam(required = false) String sourceKey,
            @RequestParam(required = false) String hostname,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        populateTableModel(inactivityBand, divergenceType, sourceType, sourceKey, hostname, page, size, model);
        return "fragments/divergence-table :: table";
    }

    private void populateTableModel(
            InactivityBand inactivityBand,
            DivergenceType divergenceType,
            SourceType sourceType,
            String sourceKey,
            String hostname,
            int page,
            int size,
            Model model) {
        String effectiveSourceKey = (sourceKey != null && !sourceKey.isBlank())
                ? sourceKey.trim().toUpperCase()
                : (sourceType != null ? sourceType.name() : null);
        DivergenceFilter filter = new DivergenceFilter(
                divergenceType, inactivityBand, sourceType, effectiveSourceKey, hostname);
        DivergencePage divergencePage = divergenceQueryService.findPage(filter, page, size);
        model.addAttribute("divergencePage", divergencePage);
        model.addAttribute("selectedBand", inactivityBand);
        model.addAttribute("selectedDivergence", divergenceType);
        model.addAttribute("selectedSource", sourceType);
        model.addAttribute("selectedSourceKey", effectiveSourceKey);
        model.addAttribute("hostname", hostname == null ? "" : hostname);
    }
}
