package com.parkpulse.web;

import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.AdConnectorConfigService;
import com.parkpulse.service.CustomConnectorConfigService;
import com.parkpulse.service.DnsConnectorConfigService;
import com.parkpulse.service.GlpiConnectorConfigService;
import com.parkpulse.service.MeshCentralConnectorConfigService;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Controlador MVC para a área de Configurações e catálogo de conectores do ParkPulse.
 */
@Controller
@RequestMapping("/settings")
public class SettingsController {

    private final AdConnectorConfigService configService;
    private final GlpiConnectorConfigService glpiConfigService;
    private final DnsConnectorConfigService dnsConfigService;
    private final MeshCentralConnectorConfigService meshCentralConfigService;
    private final CustomConnectorConfigService customConnectorConfigService;

    public SettingsController(
            AdConnectorConfigService configService,
            GlpiConnectorConfigService glpiConfigService,
            DnsConnectorConfigService dnsConfigService,
            MeshCentralConnectorConfigService meshCentralConfigService) {
        this(configService, glpiConfigService, dnsConfigService, meshCentralConfigService, null);
    }

    @Autowired
    public SettingsController(
            AdConnectorConfigService configService,
            GlpiConnectorConfigService glpiConfigService,
            DnsConnectorConfigService dnsConfigService,
            MeshCentralConnectorConfigService meshCentralConfigService,
            ObjectProvider<CustomConnectorConfigService> customConnectorConfigServiceProvider) {
        this.configService = configService;
        this.glpiConfigService = glpiConfigService;
        this.dnsConfigService = dnsConfigService;
        this.meshCentralConfigService = meshCentralConfigService;
        this.customConnectorConfigService = customConnectorConfigServiceProvider.getIfAvailable();
    }

    /** Redireciona a raiz de configurações para o catálogo de conectores. */
    @GetMapping
    public String settingsRoot() {
        return "redirect:/settings/connectors";
    }

    /** Exibe o catálogo de conectores com o status atual de cada integração. */
    @GetMapping("/connectors")
    public String connectors(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            Model model) {
        if (principal != null) {
            model.addAttribute("username", principal.getUsername());
            model.addAttribute("role", principal.getRole().name());
        }
        AdConnectorForm adForm = configService.getForm();
        boolean adConfigured = adForm.getLdapUrl() != null && !adForm.getLdapUrl().isBlank();
        GlpiConnectorForm glpiForm = glpiConfigService.getForm();
        boolean glpiConfigured = glpiForm.getBaseUrl() != null && !glpiForm.getBaseUrl().isBlank();
        DnsConnectorForm dnsForm = dnsConfigService.getForm();
        boolean dnsConfigured = dnsForm.getServer() != null && !dnsForm.getServer().isBlank();
        MeshCentralConnectorForm meshForm = meshCentralConfigService.getForm();
        boolean meshConfigured = meshForm.getUrl() != null && !meshForm.getUrl().isBlank();
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "connectors");
        model.addAttribute("adConfig", adForm);
        model.addAttribute("adConfigured", adConfigured);
        model.addAttribute("glpiConfig", glpiForm);
        model.addAttribute("glpiConfigured", glpiConfigured);
        model.addAttribute("dnsConfig", dnsForm);
        model.addAttribute("dnsConfigured", dnsConfigured);
        model.addAttribute("meshConfig", meshForm);
        model.addAttribute("meshConfigured", meshConfigured);
        model.addAttribute("customConnectors",
                customConnectorConfigService != null ? customConnectorConfigService.findAll() : List.of());
        return "pages/settings-connectors";
    }
}