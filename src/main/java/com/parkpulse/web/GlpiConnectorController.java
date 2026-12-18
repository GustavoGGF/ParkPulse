package com.parkpulse.web;

import com.parkpulse.integration.glpi.GlpiConnectionTestResult;
import com.parkpulse.integration.glpi.GlpiConnectionTester;
import com.parkpulse.integration.glpi.GlpiProperties;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.GlpiConnectorConfigService;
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
 * Controlador MVC para configuração do conector GLPI (REST API) na interface administrativa.
 */
@Controller
@RequestMapping("/settings/connectors/glpi")
public class GlpiConnectorController {

    private final GlpiConnectorConfigService configService;
    private final GlpiConnectionTester connectionTester;

    public GlpiConnectorController(
            GlpiConnectorConfigService configService,
            GlpiConnectionTester connectionTester) {
        this.configService = configService;
        this.connectionTester = connectionTester;
    }

    /** Exibe a tela de configuração do conector GLPI. */
    @GetMapping
    public String showConfig(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            Model model) {
        populateUserModel(principal, model);
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "connectors");
        model.addAttribute("form", configService.getForm());
        model.addAttribute("hasSavedTokens", configService.hasSavedTokens());
        model.addAttribute("hasSavedOauthSecrets", configService.hasSavedOauthSecrets());
        return "pages/settings-glpi";
    }

    /** Valida e persiste a configuração do conector GLPI. */
    @PostMapping
    public String saveConfig(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            @Valid @ModelAttribute("form") GlpiConnectorForm form,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            populateUserModel(principal, model);
            model.addAttribute("activeNav", "settings");
            model.addAttribute("activeSettingsTab", "connectors");
            model.addAttribute("hasSavedTokens", configService.hasSavedTokens());
            model.addAttribute("hasSavedOauthSecrets", configService.hasSavedOauthSecrets());
            return "pages/settings-glpi";
        }
        configService.save(form);
        redirectAttributes.addFlashAttribute("saved", true);
        return "redirect:/settings/connectors/glpi";
    }

    /** Endpoint HTMX para testar a conexão com o GLPI (v1 ou v2) usando os dados do formulário. */
    @PostMapping("/test")
    public String testConnection(
            @ModelAttribute("form") GlpiConnectorForm form,
            Model model) {
        GlpiProperties settings = configService.resolveSettingsForTest(form);
        GlpiConnectionTestResult result = connectionTester.testConnection(settings);
        model.addAttribute("testResult", result);
        return "fragments/glpi-test-result :: result";
    }

    private static void populateUserModel(ParkPulseUserDetails principal, Model model) {
        if (principal != null) {
            model.addAttribute("username", principal.getUsername());
            model.addAttribute("role", principal.getRole().name());
        }
    }
}