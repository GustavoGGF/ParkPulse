package com.parkpulse.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Redireciona usuários com troca de senha pendente para a tela obrigatória. */
public class ForcePasswordChangeFilter extends OncePerRequestFilter {

    /** Intercepta requisições autenticadas e exige alteração de senha no 1º acesso. */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof ParkPulseUserDetails userDetails
                && userDetails.isMustChangePassword()
                && !isAllowedPath(request.getRequestURI())) {
            response.sendRedirect(request.getContextPath() + "/change-password");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isAllowedPath(String uri) {
        return "/change-password".equals(uri)
                || "/logout".equals(uri)
                || "/login".equals(uri)
                || "/error".equals(uri)
                || uri.startsWith("/css/")
                || uri.startsWith("/js/")
                || uri.startsWith("/images/")
                || uri.startsWith("/actuator/");
    }
}
