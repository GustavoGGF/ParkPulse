package com.parkpulse.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;

/**
 * Redireciona o usuário autenticado para a URL original salva antes do login,
 * aplicando validação estrita contra open redirect e fallback seguro para {@code /}.
 */
public class SafeLoginSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private static final String DEFAULT_TARGET_URL = "/";

    private final RequestCache requestCache;
    private final ActiveSessionRegistry activeSessionRegistry;

    public SafeLoginSuccessHandler(RequestCache requestCache) {
        this(requestCache, null);
    }

    public SafeLoginSuccessHandler(
            RequestCache requestCache,
            ActiveSessionRegistry activeSessionRegistry) {
        this.requestCache = requestCache;
        this.activeSessionRegistry = activeSessionRegistry;
        setRequestCache(requestCache);
        setDefaultTargetUrl(DEFAULT_TARGET_URL);
        setAlwaysUseDefaultTargetUrl(false);
    }

    /** Redireciona para a URL salva validada ou para {@code /} caso ausente ou insegura. */
    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws ServletException, IOException {
        if (activeSessionRegistry != null) {
            activeSessionRegistry.registerLogin(request, authentication);
        }
        SavedRequest savedRequest = requestCache.getRequest(request, response);
        if (savedRequest == null) {
            clearAuthenticationAttributes(request);
            getRedirectStrategy().sendRedirect(request, response, DEFAULT_TARGET_URL);
            return;
        }
        requestCache.removeRequest(request, response);
        clearAuthenticationAttributes(request);
        String targetUrl = resolveSafeRedirectUrl(savedRequest.getRedirectUrl(), request);
        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }

    /** Valida e normaliza a URL de redirecionamento garantindo destino interno e navegável. */
    String resolveSafeRedirectUrl(String candidateUrl, HttpServletRequest request) {
        if (candidateUrl == null
                || candidateUrl.isBlank()
                || candidateUrl.indexOf('\r') >= 0
                || candidateUrl.indexOf('\n') >= 0) {
            return DEFAULT_TARGET_URL;
        }
        if (candidateUrl.startsWith("/")) {
            return resolveRelativeUrl(candidateUrl);
        }
        return resolveSameOriginAbsoluteUrl(candidateUrl, request);
    }

    private String resolveRelativeUrl(String candidateUrl) {
        if (candidateUrl.startsWith("//") || candidateUrl.startsWith("/\\")) {
            return DEFAULT_TARGET_URL;
        }
        URI uri = parseUri(candidateUrl);
        if (uri == null || uri.getScheme() != null || uri.getHost() != null) {
            return DEFAULT_TARGET_URL;
        }
        return buildSafePathWithQuery(uri.getRawPath(), uri.getRawQuery());
    }

    private String resolveSameOriginAbsoluteUrl(String candidateUrl, HttpServletRequest request) {
        URI uri = parseUri(candidateUrl);
        if (uri == null || !isSameOrigin(uri, request)) {
            return DEFAULT_TARGET_URL;
        }
        String rawPath = uri.getRawPath();
        if (rawPath == null || rawPath.isEmpty()) {
            rawPath = DEFAULT_TARGET_URL;
        }
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && rawPath.startsWith(contextPath)) {
            rawPath = rawPath.substring(contextPath.length());
        }
        if (rawPath.startsWith("//") || rawPath.startsWith("/\\")) {
            return DEFAULT_TARGET_URL;
        }
        return buildSafePathWithQuery(rawPath, uri.getRawQuery());
    }

    private boolean isSameOrigin(URI uri, HttpServletRequest request) {
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null) {
            return false;
        }
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            return false;
        }
        if (!scheme.equalsIgnoreCase(request.getScheme())) {
            return false;
        }
        if (!host.equalsIgnoreCase(request.getServerName())) {
            return false;
        }
        return effectivePort(scheme, uri.getPort()) == effectivePort(request.getScheme(), request.getServerPort());
    }

    private int effectivePort(String scheme, int port) {
        if (port != -1) {
            return port;
        }
        return "https".equalsIgnoreCase(scheme) ? 443 : 80;
    }

    private String buildSafePathWithQuery(String rawPath, String rawQuery) {
        if (NavigablePageRequestMatcher.isExcludedPath(rawPath)) {
            return DEFAULT_TARGET_URL;
        }
        return rawQuery != null ? rawPath + "?" + rawQuery : rawPath;
    }

    private URI parseUri(String candidateUrl) {
        try {
            return URI.create(candidateUrl);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
