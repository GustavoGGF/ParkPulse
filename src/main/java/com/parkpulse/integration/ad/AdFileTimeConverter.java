package com.parkpulse.integration.ad;

import java.time.Instant;

/**
 * Utilitário para conversão de timestamps Windows {@code FILETIME} (atributos como {@code lastLogonTimestamp})
 * para {@link Instant}.
 */
public final class AdFileTimeConverter {

    /** Diferença em segundos entre 1601-01-01T00:00:00Z e 1970-01-01T00:00:00Z. */
    private static final long FILETIME_EPOCH_DIFF_SECONDS = 11_644_473_600L;
    private static final long HUNDRED_NANOS_PER_SECOND = 10_000_000L;
    private static final long NEVER_EXPIRES_SENTINEL = Long.MAX_VALUE;

    private AdFileTimeConverter() {
    }

    /**
     * Converte uma string {@code FILETIME} do Active Directory em {@link Instant}.
     *
     * @param rawFileTime valor numérico em intervalos de 100ns desde 1601-01-01
     * @return instante correspondente ou {@code null} quando ausente, zero ou sentinela
     */
    public static Instant toInstant(String rawFileTime) {
        if (rawFileTime == null || rawFileTime.isBlank()) {
            return null;
        }
        long fileTime;
        try {
            fileTime = Long.parseLong(rawFileTime.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
        if (fileTime <= 0L || fileTime == NEVER_EXPIRES_SENTINEL) {
            return null;
        }
        long secondsSince1601 = fileTime / HUNDRED_NANOS_PER_SECOND;
        long remainingHundredNanos = fileTime % HUNDRED_NANOS_PER_SECOND;
        long epochSeconds = secondsSince1601 - FILETIME_EPOCH_DIFF_SECONDS;
        return Instant.ofEpochSecond(epochSeconds, remainingHundredNanos * 100L);
    }
}
