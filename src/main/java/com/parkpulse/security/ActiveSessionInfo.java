package com.parkpulse.security;

import com.parkpulse.domain.UserRole;
import java.time.Instant;

/**
 * Snapshot imutável de uma sessão autenticada ativa no ParkPulse.
 */
public record ActiveSessionInfo(
        String sessionId,
        String username,
        UserRole role,
        String ipAddress,
        String hostname,
        Long machineId,
        Instant loggedInAt,
        Instant lastActivityAt) {

    /** Retorna uma cópia da sessão com o horário de última atividade atualizado. */
    public ActiveSessionInfo withLastActivity(Instant newLastActivityAt) {
        return new ActiveSessionInfo(
                sessionId,
                username,
                role,
                ipAddress,
                hostname,
                machineId,
                loggedInAt,
                newLastActivityAt);
    }

    /** Retorna uma cópia da sessão associada a um novo identificador HTTP. */
    public ActiveSessionInfo withSessionId(String newSessionId) {
        return new ActiveSessionInfo(
                newSessionId,
                username,
                role,
                ipAddress,
                hostname,
                machineId,
                loggedInAt,
                lastActivityAt);
    }
}
