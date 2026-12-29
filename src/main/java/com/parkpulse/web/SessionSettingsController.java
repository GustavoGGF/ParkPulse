package com.parkpulse.web;

import com.parkpulse.security.ActiveSessionInfo;
import com.parkpulse.security.ActiveSessionRegistry;
import com.parkpulse.security.ParkPulseUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Controlador MVC para visualização das sessões autenticadas ativas no ParkPulse.
 */
@Controller
@RequestMapping("/settings/sessions")
public class SessionSettingsController {

    private final ActiveSessionRegistry activeSessionRegistry;
    private final Clock clock;

    public SessionSettingsController(ActiveSessionRegistry activeSessionRegistry, Clock clock) {
        this.activeSessionRegistry = activeSessionRegistry;
        this.clock = clock;
    }

    /** Exibe a página de gerenciamento/visualização de sessões ativas para administradores. */
    @GetMapping
    public String sessionsPage(
            @AuthenticationPrincipal ParkPulseUserDetails principal,
            HttpServletRequest request,
            Model model) {
        if (principal != null) {
            model.addAttribute("username", principal.getUsername());
            model.addAttribute("role", principal.getRole().name());
        }
        model.addAttribute("activeNav", "settings");
        model.addAttribute("activeSettingsTab", "sessions");
        populateSessionsModel(request, model);
        return "pages/settings-sessions";
    }

    /** Retorna o fragmento HTMX atualizado com a listagem de sessões ativas. */
    @GetMapping("/table")
    public String sessionsTable(HttpServletRequest request, Model model) {
        populateSessionsModel(request, model);
        return "fragments/active-sessions-table :: table";
    }

    private void populateSessionsModel(HttpServletRequest request, Model model) {
        List<ActiveSessionInfo> sessions = activeSessionRegistry.listActiveSessions();
        long uniqueUsers = sessions.stream()
                .map(ActiveSessionInfo::username)
                .distinct()
                .count();
        HttpSession currentSession = request.getSession(false);
        String currentSessionId = currentSession != null ? currentSession.getId() : null;

        model.addAttribute("sessions", sessions);
        model.addAttribute("currentSessionId", currentSessionId);
        model.addAttribute("totalSessions", sessions.size());
        model.addAttribute("uniqueUsers", uniqueUsers);
        model.addAttribute("refreshedAt", Instant.now(clock));
    }
}
