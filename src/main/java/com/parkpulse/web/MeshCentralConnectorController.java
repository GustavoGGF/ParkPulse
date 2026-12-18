package com.parkpulse.web;

import com.parkpulse.integration.meshcentral.MeshCentralConnectionTestResult;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.MeshCentralConnectorConfigService;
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

/** Controlador MVC para configuração do conector MeshCentral na interface administrativa. */
@Controller
@RequestMapping("/settings/connectors/meshcentral")
public class MeshCentralConnectorController {

    private final MeshCentralConnectorConfigService configService;

    public MeshCentralConnectorController(MeshCentralConnectorConfigService configService) {
        this.configService = configService;
    }

    /** Exibe a tela de configuração do conector MeshCentral. */
    @GetMapping
    public String showConfig(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            Model model) {
        populateUserModel(principal, model);
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "connectors");
        model.addAttribute("form", configService.getForm());
        return "pages/settings-meshcentral";
    }

    /** Valida e persiste a configuração do conector MeshCentral. */
    @PostMapping
    public String saveConfig(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            @Valid @ModelAttribute("form") MeshCentralConnectorForm form,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            populateUserModel(principal, model);
            model.addAttribute("activeNav", "settings");
            model.addAttribute("activeSettingsTab", "connectors");
            return "pages/settings-meshcentral";
        }
        configService.save(form);
        redirectAttributes.addFlashAttribute("saved", true);
        return "redirect:/settings/connectors/meshcentral";
    }

    /** Executa teste de conectividade WebSocket via HTMX retornando o fragmento de resultado. */
    @PostMapping("/test")
    public String testConnection(
            @ModelAttribute("form") MeshCentralConnectorForm form,
            Model model) {
        MeshCentralConnectionTestResult result = configService.testConnection(form);
        model.addAttribute("testResult", result);
        return "fragments/meshcentral-test-result :: result";
    }

    private static void populateUserModel(ParkPulseUserDetails principal, Model model) {
        if (principal != null) {
            model.addAttribute("username", principal.getUsername());
            model.addAttribute("role", principal.getRole().name());
        }
    }
}
