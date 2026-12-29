package com.parkpulse.integration.custom.mapping;

import com.parkpulse.integration.ad.AdFileTimeConverter;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAccessor;

/** Conversor flexível de timestamps para {@link Instant} suportando formatos REST, LDAP e SQL. */
public final class FlexibleTimestampParser {

    private static final DateTimeFormatter LDAP_GENERALIZED_TIME =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss[.SSS][.SS][.S]X");
    private static final DateTimeFormatter LDAP_GENERALIZED_TIME_NO_TZ =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private FlexibleTimestampParser() {
    }

    /** Converte um valor textual bruto para {@link Instant} usando o formato e timezone configurados. */
    public static Instant parse(String rawValue, String format, String customPattern, String timezone) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }
        String value = rawValue.trim();
        String effectiveFormat = (format == null || format.isBlank()) ? "ISO_8601" : format.trim().toUpperCase();
        ZoneId zoneId = resolveZone(timezone);

        try {
            return switch (effectiveFormat) {
                case "EPOCH_SECONDS" -> Instant.ofEpochSecond(Long.parseLong(value));
                case "EPOCH_MILLIS" -> Instant.ofEpochMilli(Long.parseLong(value));
                case "FILETIME" -> AdFileTimeConverter.toInstant(value);
                case "LDAP_GENERALIZED_TIME" -> parseLdapGeneralizedTime(value, zoneId);
                case "CUSTOM" -> parseCustom(value, customPattern, zoneId);
                default -> parseIsoOrFallback(value, zoneId);
            };
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static Instant parseIsoOrFallback(String value, ZoneId zoneId) {
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            // Tenta OffsetDateTime e LocalDateTime.
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException ignored) {
            // Tenta LocalDateTime.
        }
        try {
            return LocalDateTime.parse(value).atZone(zoneId).toInstant();
        } catch (DateTimeParseException ignored) {
            return LocalDate.parse(value).atStartOfDay(zoneId).toInstant();
        }
    }

    private static Instant parseLdapGeneralizedTime(String value, ZoneId zoneId) {
        String normalized = value.endsWith("Z") ? value : value;
        try {
            return OffsetDateTime.parse(normalized, LDAP_GENERALIZED_TIME).toInstant();
        } catch (DateTimeParseException ignored) {
            String digits = normalized.replaceAll("\\..*$", "").replace("Z", "");
            return LocalDateTime.parse(digits, LDAP_GENERALIZED_TIME_NO_TZ).atZone(zoneId).toInstant();
        }
    }

    private static Instant parseCustom(String value, String customPattern, ZoneId zoneId) {
        if (customPattern == null || customPattern.isBlank()) {
            return parseIsoOrFallback(value, zoneId);
        }
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(customPattern.trim());
        TemporalAccessor parsed = formatter.parseBest(
                value, OffsetDateTime::from, LocalDateTime::from, LocalDate::from);
        if (parsed instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (parsed instanceof LocalDateTime ldt) {
            return ldt.atZone(zoneId).toInstant();
        }
        return ((LocalDate) parsed).atStartOfDay(zoneId).toInstant();
    }

    private static ZoneId resolveZone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(timezone.trim());
        } catch (RuntimeException ex) {
            return ZoneOffset.UTC;
        }
    }
}
