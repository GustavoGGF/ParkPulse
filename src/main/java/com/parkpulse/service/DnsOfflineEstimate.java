package com.parkpulse.service;

import java.time.Duration;
import java.time.Instant;

/** Estimativa de tempo sem registro no DNS baseada no último contato registrado no AD. */
public record DnsOfflineEstimate(Instant adLastSeenAt, String formattedElapsed) {

    /** Calcula a estimativa a partir do último contato do AD e do instante atual. */
    public static DnsOfflineEstimate from(Instant adLastSeenAt, Instant now) {
        if (adLastSeenAt == null || now == null) {
            return null;
        }
        Duration elapsed = Duration.between(adLastSeenAt, now);
        return new DnsOfflineEstimate(adLastSeenAt, formatElapsed(elapsed));
    }

    private static String formatElapsed(Duration elapsed) {
        if (elapsed.isNegative() || elapsed.toHours() < 1) {
            return "menos de 1 hora";
        }
        long days = elapsed.toDays();
        int hours = elapsed.toHoursPart();
        if (days == 0) {
            return formatHours(hours);
        }
        String dayPart = days == 1 ? "1 dia" : days + " dias";
        if (hours == 0) {
            return dayPart;
        }
        return dayPart + " e " + formatHours(hours);
    }

    private static String formatHours(int hours) {
        return hours == 1 ? "1 hora" : hours + " horas";
    }
}
