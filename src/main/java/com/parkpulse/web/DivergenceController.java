package com.parkpulse.web;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceType;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.DivergenceFilter;
import com.parkpulse.service.DivergencePage;
import com.parkpulse.service.DivergenceQueryService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Controlador MVC para listagem interativa e filtrada de divergências via HTMX. */
@Controller
public class DivergenceController {

    private final DivergenceQueryService divergenceQueryService;

    public DivergenceController(DivergenceQueryService divergenceQueryService) {
        this.divergenceQueryService = divergenceQueryService;
    }

    /** Exibe a página dedicada de divergências com filtros e tabela inicial. */
    @GetMapping("/divergences")
    public String divergences(
            @AuthenticationPrincipal ParkPulseUserDetails userDetails,
            @RequestParam(required = false) InactivityBand inactivityBand,
            @RequestParam(required = false) DivergenceType divergenceType,
            @RequestParam(required = false) SourceType sourceType,
            @RequestParam(required = false) String hostname,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        model.addAttribute("username", userDetails.getUsername());
        model.addAttribute("role", userDetails.getRole().name());
        model.addAttribute("activeNav", "divergences");
        model.addAttribute("inactivityBands", InactivityBand.values());
        model.addAttribute("divergenceTypes", DivergenceType.values());
        model.addAttribute("sourceTypes", SourceType.values());
        populateTableModel(inactivityBand, divergenceType, sourceType, hostname, page, size, model);
        return "pages/divergences";
    }

    /** Retorna o fragmento HTMX da tabela de divergências paginada e filtrada. */
    @GetMapping("/divergences/table")
    public String divergencesTable(
            @RequestParam(required = false) InactivityBand inactivityBand,
            @RequestParam(required = false) DivergenceType divergenceType,
            @RequestParam(required = false) SourceType sourceType,
            @RequestParam(required = false) String hostname,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        populateTableModel(inactivityBand, divergenceType, sourceType, hostname, page, size, model);
        return "fragments/divergence-table :: table";
    }

    private void populateTableModel(
            InactivityBand inactivityBand,
            DivergenceType divergenceType,
            SourceType sourceType,
            String hostname,
            int page,
            int size,
            Model model) {
        DivergenceFilter filter = new DivergenceFilter(divergenceType, inactivityBand, sourceType, hostname);
        DivergencePage divergencePage = divergenceQueryService.findPage(filter, page, size);
        model.addAttribute("divergencePage", divergencePage);
        model.addAttribute("selectedBand", inactivityBand);
        model.addAttribute("selectedDivergence", divergenceType);
        model.addAttribute("selectedSource", sourceType);
        model.addAttribute("hostname", hostname == null ? "" : hostname);
    }
}
