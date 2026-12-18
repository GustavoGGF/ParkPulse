package com.parkpulse.web;

import com.parkpulse.security.ParkPulseUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Controlador da página inicial autenticada do ParkPulse. */
@Controller
public class DashboardController {

    /** Exibe o painel inicial do ParkPulse para o usuário autenticado. */
    @GetMapping("/")
    public String dashboard(
            @AuthenticationPrincipal ParkPulseUserDetails userDetails,
            Model model) {
        model.addAttribute("username", userDetails.getUsername());
        model.addAttribute("role", userDetails.getRole().name());
        model.addAttribute("activeNav", "dashboard");
        return "pages/dashboard";
    }
}