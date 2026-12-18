package com.parkpulse.web;

import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.AdConnectorConfigService;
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

    public SettingsController(AdConnectorConfigService configService) {
        this.configService = configService;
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
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "connectors");
        model.addAttribute("adConfig", adForm);
        model.addAttribute("adConfigured", adConfigured);
        return "pages/settings-connectors";
    }
}
