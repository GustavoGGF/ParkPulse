package com.parkpulse.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.security.web.session.HttpSessionIdChangedEvent;
import org.springframework.stereotype.Component;

/**
 * Registro em memória e thread-safe das sessões autenticadas ativas no ParkPulse.
 */
@Component
public class ActiveSessionRegistry {

    private static final Comparator<ActiveSessionInfo> SESSION_ORDER = Comparator
            .comparing(ActiveSessionInfo::lastActivityAt, Comparator.reverseOrder())
            .thenComparing(ActiveSessionInfo::username, String.CASE_INSENSITIVE_ORDER);

    private final ConcurrentHashMap<String, ActiveSessionInfo> sessions = new ConcurrentHashMap<>();
    private final ClientIpResolver clientIpResolver;
    private final ClientHostnameResolver clientHostnameResolver;
    private final Clock clock;

    @Autowired
    public ActiveSessionRegistry(
            ClientIpResolver clientIpResolver,
            ClientHostnameResolver clientHostnameResolver,
            Clock clock) {
        this.clientIpResolver = clientIpResolver;
        this.clientHostnameResolver = clientHostnameResolver;
        this.clock = clock;
    }

    /**
     * Registra uma nova sessão autenticada capturando IP e hostname de origem.
     */
    public void registerLogin(HttpServletRequest request, Authentication authentication) {
        HttpSession session = request != null ? request.getSession(false) : null;
        if (session == null || authentication == null
                || !(authentication.getPrincipal() instanceof ParkPulseUserDetails userDetails)) {
            return;
        }
        String ipAddress = clientIpResolver.resolve(request);
        ClientHostnameResolver.ResolvedHost resolvedHost = clientHostnameResolver.resolve(ipAddress);
        Instant now = Instant.now(clock);
        ActiveSessionInfo info = new ActiveSessionInfo(
                session.getId(),
                userDetails.getUsername(),
                userDetails.getRole(),
                ipAddress,
                resolvedHost.hostname(),
                resolvedHost.machineId(),
                now,
                now);
        sessions.put(session.getId(), info);
    }

    /**
     * Atualiza o carimbo de última atividade ou registra a sessão caso ainda não esteja rastreada.
     */
    public void recordActivity(HttpServletRequest request, Authentication authentication) {
        HttpSession session = request != null ? request.getSession(false) : null;
        if (session == null || authentication == null
                || !(authentication.getPrincipal() instanceof ParkPulseUserDetails)) {
            return;
        }
        String sessionId = session.getId();
        Instant now = Instant.now(clock);
        ActiveSessionInfo updated = sessions.computeIfPresent(
                sessionId,
                (id, existing) -> existing.withLastActivity(now));
        if (updated == null) {
            registerLogin(request, authentication);
        }
    }

    /**
     * Remove explicitamente uma sessão encerrada pelo seu identificador.
     */
    public void removeSession(String sessionId) {
        if (sessionId != null) {
            sessions.remove(sessionId);
        }
    }

    /**
     * Retorna todas as sessões ativas ordenadas pela última atividade mais recente.
     */
    public List<ActiveSessionInfo> listActiveSessions() {
        return sessions.values().stream()
                .sorted(SESSION_ORDER)
                .toList();
    }

    /** Remove sessões expiradas ou invalidadas publicadas pelo servlet container. */
    @EventListener
    public void onSessionDestroyed(HttpSessionDestroyedEvent event) {
        if (event != null) {
            removeSession(event.getId());
        }
    }

    /** Atualiza o identificador de sessão após rotação de segurança (session fixation protection). */
    @EventListener
    public void onSessionIdChanged(HttpSessionIdChangedEvent event) {
        if (event == null || event.getOldSessionId() == null || event.getNewSessionId() == null) {
            return;
        }
        ActiveSessionInfo previous = sessions.remove(event.getOldSessionId());
        if (previous != null) {
            sessions.put(event.getNewSessionId(), previous.withSessionId(event.getNewSessionId()));
        }
    }
}
