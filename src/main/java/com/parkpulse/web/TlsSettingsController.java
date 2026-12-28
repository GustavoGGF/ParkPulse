package com.parkpulse.web;

import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.TlsConfigService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Controlador MVC para configuração e importação de certificado SSL/TLS (HTTPS) em {@code /settings/tls}.
 */
@Controller
@RequestMapping("/settings/tls")
public class TlsSettingsController {

    private final TlsConfigService tlsConfigService;

    public TlsSettingsController(TlsConfigService tlsConfigService) {
        this.tlsConfigService = tlsConfigService;
    }

    /** Exibe a tela de configuração de SSL/TLS. */
    @GetMapping
    public String view(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            HttpServletRequest request,
            Model model) {
        TlsConfigForm form = tlsConfigService.getForm();
        populateCommon(principal, model, request, form.getHttpsPublicPort());
        model.addAttribute("tlsForm", form);
        return "pages/settings-tls";
    }

    /** Salva as configurações de SSL/TLS e importa certificado/chave via upload ou texto PEM. */
    @PostMapping
    public String save(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            @Valid @ModelAttribute("tlsForm") TlsConfigForm form,
            BindingResult bindingResult,
            @RequestParam(value = "certificateFile", required = false) MultipartFile certificateFile,
            @RequestParam(value = "privateKeyFile", required = false) MultipartFile privateKeyFile,
            HttpServletRequest request,
            Model model,
            RedirectAttributes redirectAttributes) {
        populateCommon(principal, model, request, form.getHttpsPublicPort());
        if (bindingResult.hasErrors()) {
            copyMetadata(tlsConfigService.getForm(), form);
            return "pages/settings-tls";
        }
        try {
            String uploadedCert = readMultipartText(certificateFile);
            String uploadedKey = readMultipartText(privateKeyFile);
            tlsConfigService.save(form, uploadedCert, uploadedKey);
            redirectAttributes.addFlashAttribute("saved", true);
            return "redirect:/settings/tls";
        } catch (IllegalArgumentException | IOException ex) {
            copyMetadata(tlsConfigService.getForm(), form);
            model.addAttribute("errorMessage", ex.getMessage());
            return "pages/settings-tls";
        }
    }

    /** Remove o certificado e a chave privada armazenados, desabilitando o TLS. */
    @PostMapping("/remove")
    public String remove(RedirectAttributes redirectAttributes) {
        tlsConfigService.removeCertificate();
        redirectAttributes.addFlashAttribute("removed", true);
        return "redirect:/settings/tls";
    }

    private static String readMultipartText(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return null;
        }
        return new String(file.getBytes(), StandardCharsets.UTF_8);
    }

    private static void copyMetadata(TlsConfigForm source, TlsConfigForm target) {
        target.setHasCertificate(source.isHasCertificate());
        target.setHasPrivateKey(source.isHasPrivateKey());
        target.setSubjectCn(source.getSubjectCn());
        target.setIssuerCn(source.getIssuerCn());
        target.setNotBefore(source.getNotBefore());
        target.setNotAfter(source.getNotAfter());
        target.setExpired(source.isExpired());
    }

    private void populateCommon(
            ParkPulseUserDetails principal,
            Model model,
            HttpServletRequest request,
            int httpsPublicPort) {
        if (principal != null) {
            model.addAttribute("username", principal.getUsername());
            model.addAttribute("role", principal.getRole().name());
        }
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "tls");
        model.addAttribute("exportConfigured", tlsConfigService.isExportConfigured());
        model.addAttribute("httpsUrl", buildHttpsUrl(request, httpsPublicPort));
    }

    private static String buildHttpsUrl(HttpServletRequest request, int httpsPublicPort) {
        String host = request.getServerName();
        if (httpsPublicPort == 443) {
            return "https://" + host;
        }
        return "https://" + host + ":" + httpsPublicPort;
    }
}
