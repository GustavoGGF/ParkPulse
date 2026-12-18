package com.parkpulse.web;

import com.parkpulse.integration.dns.DnsConnectionTestResult;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.DnsConnectorConfigService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Controlador MVC para configuração do conector DNS na interface administrativa.
 */
@Controller
@RequestMapping("/settings/connectors/dns")
public class DnsConnectorController {

    private final DnsConnectorConfigService configService;

    public DnsConnectorController(DnsConnectorConfigService configService) {
        this.configService = configService;
    }

    /** Exibe a tela de configuração do conector DNS. */
    @GetMapping
    public String showConfig(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            Model model) {
        populateUserModel(principal, model);
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "connectors");
        model.addAttribute("form", configService.getForm());
        return "pages/settings-dns";
    }

    /** Valida e persiste a configuração do conector DNS. */
    @PostMapping
    public String saveConfig(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            @Valid @ModelAttribute("form") DnsConnectorForm form,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            populateUserModel(principal, model);
            model.addAttribute("activeNav", "settings");
            model.addAttribute("activeSettingsTab", "connectors");
            return "pages/settings-dns";
        }
        configService.save(form);
        redirectAttributes.addFlashAttribute("saved", true);
        return "redirect:/settings/connectors/dns";
    }

    /** Executa teste de conectividade DNS via HTMX retornando o fragmento de resultado. */
    @PostMapping("/test")
    public String testConnection(
            @ModelAttribute("form") DnsConnectorForm form,
            Model model) {
        DnsConnectionTestResult result = configService.testConnection(form);
        model.addAttribute("testResult", result);
        return "fragments/dns-test-result :: result";
    }

    private static void populateUserModel(ParkPulseUserDetails principal, Model model) {
        if (principal != null) {
            model.addAttribute("username", principal.getUsername());
            model.addAttribute("role", principal.getRole().name());
        }
    }
}
