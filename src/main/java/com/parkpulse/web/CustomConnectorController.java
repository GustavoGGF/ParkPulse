package com.parkpulse.web;

import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.CustomConnectorConfigService;
import com.parkpulse.service.CustomConnectorTestResult;
import com.parkpulse.service.CustomConnectorTestService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Controlador MVC/HTMX para criação, edição, exclusão e teste de conectores customizados. */
@Controller
@RequestMapping("/settings/connectors/custom")
public class CustomConnectorController {

    private final CustomConnectorConfigService configService;
    private final CustomConnectorTestService testService;

    public CustomConnectorController(
            CustomConnectorConfigService configService,
            CustomConnectorTestService testService) {
        this.configService = configService;
        this.testService = testService;
    }

    /** Exibe o formulário para cadastro de um novo conector customizado. */
    @GetMapping("/new")
    public String newConnector(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            Model model) {
        populateCommonModel(principal, model, new CustomConnectorForm(), false, false);
        return "pages/settings-custom-connector";
    }

    /** Exibe o formulário de edição de um conector customizado existente. */
    @GetMapping("/{id}")
    public String editConnector(
            @PathVariable Long id,
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            Model model,
            RedirectAttributes redirectAttributes) {
        return configService.findFormById(id)
                .map(form -> {
                    populateCommonModel(principal, model, form, true, configService.hasSavedSecrets(id));
                    return "pages/settings-custom-connector";
                })
                .orElseGet(() -> {
                    redirectAttributes.addFlashAttribute("errorMessage", "Conector customizado não encontrado.");
                    return "redirect:/settings/connectors";
                });
    }

    /** Valida e persiste um novo conector customizado. */
    @PostMapping
    public String create(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            @Valid @ModelAttribute("form") CustomConnectorForm form,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            populateCommonModel(principal, model, form, false, false);
            return "pages/settings-custom-connector";
        }
        try {
            var created = configService.create(form);
            redirectAttributes.addFlashAttribute("saved", true);
            redirectAttributes.addFlashAttribute("savedMessage", "Conector customizado criado com sucesso.");
            return "redirect:/settings/connectors/custom/" + created.getId();
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            populateCommonModel(principal, model, form, false, false);
            return "pages/settings-custom-connector";
        }
    }

    /** Valida e atualiza um conector customizado existente. */
    @PostMapping("/{id}")
    public String update(
            @PathVariable Long id,
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            @Valid @ModelAttribute("form") CustomConnectorForm form,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {
        form.setId(id);
        boolean hasSecrets = configService.hasSavedSecrets(id);
        if (bindingResult.hasErrors()) {
            populateCommonModel(principal, model, form, true, hasSecrets);
            return "pages/settings-custom-connector";
        }
        try {
            configService.update(id, form);
            redirectAttributes.addFlashAttribute("saved", true);
            redirectAttributes.addFlashAttribute("savedMessage", "Conector customizado atualizado com sucesso.");
            return "redirect:/settings/connectors/custom/" + id;
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            populateCommonModel(principal, model, form, true, hasSecrets);
            return "pages/settings-custom-connector";
        }
    }

    /** Alterna o estado habilitado/desabilitado de um conector customizado. */
    @PostMapping("/{id}/toggle")
    public String toggle(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            var updated = configService.toggleEnabled(id);
            String state = updated.isEnabled() ? "habilitado" : "desabilitado";
            redirectAttributes.addFlashAttribute("savedMessage",
                    "Conector " + updated.getDisplayName() + " " + state + ".");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/settings/connectors";
    }

    /** Exclui um conector customizado e seus registros associados. */
    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            configService.delete(id);
            redirectAttributes.addFlashAttribute("savedMessage", "Conector customizado excluído com sucesso.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/settings/connectors";
    }

    /** Executa teste de conectividade e retorna fragmento HTMX com prévia de snapshots. */
    @PostMapping("/test")
    public String test(@ModelAttribute("form") CustomConnectorForm form, Model model) {
        CustomConnectorTestResult result = testService.test(form);
        model.addAttribute("testResult", result);
        return "fragments/custom-connector-test-result :: result";
    }

    /** Retorna o fragmento HTMX contendo os campos específicos do protocolo selecionado. */
    @GetMapping("/protocol-fields")
    public String protocolFields(
            @RequestParam CustomConnectorProtocol protocol,
            @RequestParam(required = false, defaultValue = "NONE") CustomConnectorAuthType authType,
            Model model) {
        CustomConnectorForm form = new CustomConnectorForm();
        form.setProtocol(protocol);
        form.setAuthType(authType);
        model.addAttribute("form", form);
        model.addAttribute("authTypes", CustomConnectorAuthType.values());
        return "fragments/custom-connector-protocol-fields :: fields";
    }

    /** Retorna o fragmento HTMX contendo apenas os campos do modo de autenticação selecionado. */
    @GetMapping("/auth-fields")
    public String authFields(
            @RequestParam CustomConnectorAuthType authType,
            Model model) {
        CustomConnectorForm form = new CustomConnectorForm();
        form.setAuthType(authType);
        model.addAttribute("form", form);
        return "fragments/custom-connector-auth-fields :: fields";
    }

    private void populateCommonModel(
            ParkPulseUserDetails principal,
            Model model,
            CustomConnectorForm form,
            boolean editMode,
            boolean hasSavedSecrets) {
        if (principal != null) {
            model.addAttribute("username", principal.getUsername());
            model.addAttribute("role", principal.getRole().name());
        }
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "connectors");
        model.addAttribute("form", form);
        model.addAttribute("editMode", editMode);
        model.addAttribute("hasSavedSecrets", hasSavedSecrets);
        model.addAttribute("protocols", CustomConnectorProtocol.values());
        model.addAttribute("categories", CustomConnectorCategory.values());
        model.addAttribute("authTypes", CustomConnectorAuthType.values());
    }
}
