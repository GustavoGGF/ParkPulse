package com.parkpulse.web;

import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.DashboardSummaryService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Controlador da página inicial autenticada do ParkPulse. */
@Controller
public class DashboardController {

    private final DashboardSummaryService dashboardSummaryService;
    private final ObjectProvider<BuildProperties> buildPropertiesProvider;

    public DashboardController(
            DashboardSummaryService dashboardSummaryService,
            ObjectProvider<BuildProperties> buildPropertiesProvider) {
        this.dashboardSummaryService = dashboardSummaryService;
        this.buildPropertiesProvider = buildPropertiesProvider;
    }

    /** Exibe o painel inicial do ParkPulse com KPIs consolidados para o usuário autenticado. */
    @GetMapping("/")
    public String dashboard(
            @AuthenticationPrincipal ParkPulseUserDetails userDetails,
            Model model) {
        model.addAttribute("username", userDetails.getUsername());
        model.addAttribute("role", userDetails.getRole().name());
        model.addAttribute("activeNav", "dashboard");
        model.addAttribute("summary", dashboardSummaryService.getSummary());
        model.addAttribute("appVersion", resolveAppVersion());
        return "pages/dashboard";
    }

    private String resolveAppVersion() {
        BuildProperties buildProperties = buildPropertiesProvider.getIfAvailable();
        if (buildProperties != null && buildProperties.getVersion() != null && !buildProperties.getVersion().isBlank()) {
            return buildProperties.getVersion();
        }
        return "dev";
    }
}
