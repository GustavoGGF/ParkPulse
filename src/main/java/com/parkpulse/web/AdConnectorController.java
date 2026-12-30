package com.parkpulse.web;

import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.integration.ad.AdConnectionTestResult;
import com.parkpulse.integration.ad.AdLdapClient;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.AdConnectorConfigService;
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
 * Controlador MVC/HTMX para configuração do conector Active Directory (LDAP) no estilo Keycloak.
 */
@Controller
@RequestMapping("/settings/connectors/ad")
public class AdConnectorController {

    private final AdConnectorConfigService configService;
    private final AdLdapClient ldapClient;

    public AdConnectorController(AdConnectorConfigService configService, AdLdapClient ldapClient) {
        this.configService = configService;
        this.ldapClient = ldapClient;
    }

    /** Exibe a tela de configuração do conector Active Directory. */
    @GetMapping
    public String showConfig(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            Model model) {
        populateUserModel(principal, model);
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "connectors");
        model.addAttribute("form", configService.getForm());
        model.addAttribute("hasSavedPassword", configService.hasSavedPassword());
        return "pages/settings-ad";
    }

    /** Valida e persiste a configuração do conector Active Directory. */
    @PostMapping
    public String saveConfig(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            @Valid @ModelAttribute("form") AdConnectorForm form,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            populateUserModel(principal, model);
            model.addAttribute("activeNav", "settings");
            model.addAttribute("activeSettingsTab", "connectors");
            model.addAttribute("hasSavedPassword", configService.hasSavedPassword());
            return "pages/settings-ad";
        }
        configService.save(form);
        redirectAttributes.addFlashAttribute("saved", true);
        return "redirect:/settings/connectors/ad";
    }

    /** Endpoint HTMX para testar a conexão LDAP/AD usando exclusivamente a configuração salva. */
    @PostMapping("/test")
    public String testConnection(Model model) {
        AdConnectionTestResult result = configService.resolveSavedSettingsForTest()
                .map(ldapClient::testConnection)
                .orElseGet(() -> AdConnectionTestResult.failure(
                        "Salve a configuração do Active Directory antes de testar a conexão.", 0L));
        model.addAttribute("testResult", result);
        return "fragments/ad-test-result :: result";
    }

    private static void populateUserModel(ParkPulseUserDetails principal, Model model) {
        if (principal != null) {
            model.addAttribute("username", principal.getUsername());
            model.addAttribute("role", principal.getRole().name());
        }
    }
}