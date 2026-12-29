package com.parkpulse.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Atualiza a última atividade das sessões autenticadas a cada requisição navegável ou de API.
 */
public class ActiveSessionTrackingFilter extends OncePerRequestFilter {

    private static final List<String> IGNORED_PREFIXES = List.of(
            "/css/",
            "/js/",
            "/images/",
            "/actuator/",
            "/login",
            "/error");

    private final ActiveSessionRegistry activeSessionRegistry;

    public ActiveSessionTrackingFilter(ActiveSessionRegistry activeSessionRegistry) {
        this.activeSessionRegistry = activeSessionRegistry;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
        }
        if (path == null) {
            return false;
        }
        for (String prefix : IGNORED_PREFIXES) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof ParkPulseUserDetails) {
            activeSessionRegistry.recordActivity(request, authentication);
        }
        filterChain.doFilter(request, response);
    }
}
