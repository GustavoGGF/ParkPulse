package com.parkpulse.web;

import com.parkpulse.domain.SourceType;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.MachineDetail;
import com.parkpulse.service.MachineDetailService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

/** Controlador MVC para visualização detalhada dos registros por fonte de uma máquina. */
@Controller
public class MachineDetailController {

    private static final List<SourceType> DISPLAY_SOURCES =
            List.of(SourceType.AD, SourceType.DNS, SourceType.GLPI, SourceType.MESHCENTRAL);

    private final MachineDetailService machineDetailService;

    public MachineDetailController(MachineDetailService machineDetailService) {
        this.machineDetailService = machineDetailService;
    }

    /** Exibe a página de detalhe da máquina com seus SourceRecords lado a lado. */
    @GetMapping("/machines/{id}")
    public String machineDetail(
            @PathVariable Long id,
            @AuthenticationPrincipal ParkPulseUserDetails userDetails,
            Model model) {
        MachineDetail detail = machineDetailService.findDetail(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));

        model.addAttribute("username", userDetails.getUsername());
        model.addAttribute("role", userDetails.getRole().name());
        model.addAttribute("activeNav", "divergences");
        model.addAttribute("detail", detail);
        model.addAttribute("displaySources", DISPLAY_SOURCES);
        model.addAttribute("autoLoadDns", detail.recordFor(SourceType.DNS) == null);
        return "pages/machine-detail";
    }

    /** Executa verificação DNS/AD sob demanda via HTMX e retorna apenas o card DNS atualizado. */
    @PostMapping("/machines/{id}/dns-check")
    public String checkDns(@PathVariable Long id, Model model, HttpServletResponse response) {
        Optional<MachineDetail> detailOpt = machineDetailService.refreshDns(id);
        if (detailOpt.isEmpty()) {
            response.setHeader("HX-Redirect", "/divergences");
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found");
        }
        MachineDetail detail = detailOpt.get();

        model.addAttribute("detail", detail);
        model.addAttribute("rec", detail.recordFor(SourceType.DNS));
        model.addAttribute("autoLoadDns", false);
        return "fragments/machine-dns-card :: dnsCard";
    }
}