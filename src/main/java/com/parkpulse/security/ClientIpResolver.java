package com.parkpulse.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Resolve o endereço IP real do cliente considerando headers de proxy reverso.
 */
@Component
public class ClientIpResolver {

    static final String UNKNOWN_IP = "Desconhecido";
    private static final String HEADER_X_FORWARDED_FOR = "X-Forwarded-For";
    private static final String HEADER_X_REAL_IP = "X-Real-IP";
    private static final String IPV6_LOOPBACK_FULL = "0:0:0:0:0:0:0:1";
    private static final String IPV6_LOOPBACK_SHORT = "::1";
    private static final String IPV4_LOOPBACK = "127.0.0.1";

    /**
     * Extrai e normaliza o endereço IP do cliente a partir da requisição HTTP.
     */
    public String resolve(HttpServletRequest request) {
        if (request == null) {
            return UNKNOWN_IP;
        }
        String forwardedFor = extractFirstForwardedIp(request.getHeader(HEADER_X_FORWARDED_FOR));
        if (forwardedFor != null) {
            return normalize(forwardedFor);
        }
        String realIp = trimToNull(request.getHeader(HEADER_X_REAL_IP));
        if (realIp != null) {
            return normalize(realIp);
        }
        String remoteAddr = trimToNull(request.getRemoteAddr());
        return remoteAddr != null ? normalize(remoteAddr) : UNKNOWN_IP;
    }

    private String extractFirstForwardedIp(String headerValue) {
        String raw = trimToNull(headerValue);
        if (raw == null) {
            return null;
        }
        for (String part : raw.split(",")) {
            String candidate = trimToNull(part);
            if (candidate != null) {
                return candidate;
            }
        }
        return null;
    }

    private String normalize(String ip) {
        if (IPV6_LOOPBACK_FULL.equals(ip) || IPV6_LOOPBACK_SHORT.equals(ip)) {
            return IPV4_LOOPBACK;
        }
        return ip;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
