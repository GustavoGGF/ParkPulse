package com.parkpulse.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Seleciona apenas requisições GET navegáveis para preservação no {@code RequestCache},
 * ignorando fragmentos HTMX, endpoints internos e ativos estáticos.
 */
public class NavigablePageRequestMatcher implements RequestMatcher {

    private static final String HX_REQUEST_HEADER = "HX-Request";

    /** Verifica se a requisição deve ser salva para redirecionamento pós-login. */
    @Override
    public boolean matches(HttpServletRequest request) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        if ("true".equalsIgnoreCase(request.getHeader(HX_REQUEST_HEADER))) {
            return false;
        }
        String path = extractApplicationPath(request);
        return !isExcludedPath(path);
    }

    /** Indica se o caminho informado é interno, estático ou não navegável após login. */
    public static boolean isExcludedPath(String path) {
        if (path == null || path.isBlank()) {
            return true;
        }
        return "/login".equals(path)
                || "/logout".equals(path)
                || "/error".equals(path)
                || "/favicon.ico".equals(path)
                || path.startsWith("/error/")
                || path.startsWith("/css/")
                || path.startsWith("/js/")
                || path.startsWith("/images/")
                || path.startsWith("/webjars/");
    }

    private String extractApplicationPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return "";
        }
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }
}
