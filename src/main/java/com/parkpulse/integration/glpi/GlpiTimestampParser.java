package com.parkpulse.integration.glpi;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Utilitário para conversão de timestamps retornados pela REST API do GLPI para {@link Instant}.
 */
public final class GlpiTimestampParser {

    private static final DateTimeFormatter GLPI_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private GlpiTimestampParser() {
    }

    /** Converte uma string de data/hora do GLPI (UTC) ou ISO-8601 em {@link Instant}. */
    public static Instant parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        try {
            return LocalDateTime.parse(trimmed, GLPI_FORMATTER).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException ignored) {
            try {
                return Instant.parse(trimmed);
            } catch (DateTimeParseException ex) {
                return null;
            }
        }
    }
}