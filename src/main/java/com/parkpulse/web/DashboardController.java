package com.parkpulse.web;

import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.AdConnectorConfigService;
import com.parkpulse.service.CustomConnectorConfigService;
import com.parkpulse.service.DashboardSummaryService;
import com.parkpulse.service.DnsConnectorConfigService;
import com.parkpulse.service.GlpiConnectorConfigService;
import com.parkpulse.service.MeshCentralConnectorConfigService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Controlador da página inicial autenticada do ParkPulse. */
@Controller
public class DashboardController {

    private final DashboardSummaryService dashboardSummaryService;
    private final AdConnectorConfigService adConnectorConfigService;
    private final GlpiConnectorConfigService glpiConnectorConfigService;
    private final DnsConnectorConfigService dnsConnectorConfigService;
    private final MeshCentralConnectorConfigService meshCentralConnectorConfigService;
    private final ObjectProvider<BuildProperties> buildPropertiesProvider;
    private final CustomConnectorConfigService customConnectorConfigService;

    public DashboardController(
            DashboardSummaryService dashboardSummaryService,
            AdConnectorConfigService adConnectorConfigService,
            GlpiConnectorConfigService glpiConnectorConfigService,
            DnsConnectorConfigService dnsConnectorConfigService,
            MeshCentralConnectorConfigService meshCentralConnectorConfigService,
            ObjectProvider<BuildProperties> buildPropertiesProvider) {
        this(
                dashboardSummaryService,
                adConnectorConfigService,
                glpiConnectorConfigService,
                dnsConnectorConfigService,
                meshCentralConnectorConfigService,
                buildPropertiesProvider,
                null);
    }

    @Autowired
    public DashboardController(
            DashboardSummaryService dashboardSummaryService,
            AdConnectorConfigService adConnectorConfigService,
            GlpiConnectorConfigService glpiConnectorConfigService,
            DnsConnectorConfigService dnsConnectorConfigService,
            MeshCentralConnectorConfigService meshCentralConnectorConfigService,
            ObjectProvider<BuildProperties> buildPropertiesProvider,
            ObjectProvider<CustomConnectorConfigService> customConnectorConfigServiceProvider) {
        this.dashboardSummaryService = dashboardSummaryService;
        this.adConnectorConfigService = adConnectorConfigService;
        this.glpiConnectorConfigService = glpiConnectorConfigService;
        this.dnsConnectorConfigService = dnsConnectorConfigService;
        this.meshCentralConnectorConfigService = meshCentralConnectorConfigService;
        this.buildPropertiesProvider = buildPropertiesProvider;
        this.customConnectorConfigService = customConnectorConfigServiceProvider != null
                ? customConnectorConfigServiceProvider.getIfAvailable()
                : null;
    }

    /** Exibe o painel inicial do ParkPulse com KPIs consolidados para o usuário autenticado. */
    @GetMapping("/")
    public String dashboard(
            @AuthenticationPrincipal ParkPulseUserDetails userDetails,
            Model model) {
        AdConnectorForm adForm = adConnectorConfigService.getForm();
        GlpiConnectorForm glpiForm = glpiConnectorConfigService.getForm();
        DnsConnectorForm dnsForm = dnsConnectorConfigService.getForm();
        MeshCentralConnectorForm meshForm = meshCentralConnectorConfigService.getForm();
        boolean adPrimaryReady = adForm != null
                && adForm.isEnabled()
                && isNotBlank(adForm.getLdapUrl());
        boolean hasAnyConnector = (adForm != null && isNotBlank(adForm.getLdapUrl()))
                || (glpiForm != null && isNotBlank(glpiForm.getBaseUrl()))
                || (dnsForm != null && isNotBlank(dnsForm.getServer()))
                || (meshForm != null && isNotBlank(meshForm.getUrl()))
                || (customConnectorConfigService != null && !customConnectorConfigService.findAll().isEmpty());
        model.addAttribute("username", userDetails.getUsername());
        model.addAttribute("role", userDetails.getRole().name());
        model.addAttribute("activeNav", "dashboard");
        model.addAttribute("summary", dashboardSummaryService.getSummary());
        model.addAttribute("appVersion", resolveAppVersion());
        model.addAttribute("adPrimaryReady", adPrimaryReady);
        model.addAttribute("hasAnyConnector", hasAnyConnector);
        return "pages/dashboard";
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String resolveAppVersion() {
        BuildProperties buildProperties = buildPropertiesProvider.getIfAvailable();
        if (buildProperties != null && buildProperties.getVersion() != null && !buildProperties.getVersion().isBlank()) {
            return buildProperties.getVersion();
        }
        return "dev";
    }
}
