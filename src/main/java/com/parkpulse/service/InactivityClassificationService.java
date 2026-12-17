package com.parkpulse.service;

import com.parkpulse.config.InactivityProperties;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceRecord;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Serviço responsável por classificar a faixa de inatividade de máquinas com base em limiares configuráveis.
 */
@Service
public class InactivityClassificationService {

    private final InactivityProperties properties;
    private final Clock clock;

    public InactivityClassificationService(InactivityProperties properties, Clock clock) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /** Classifica a faixa de inatividade a partir do timestamp da última visualização. */
    public InactivityBand classify(Instant lastSeenAt) {
        Objects.requireNonNull(lastSeenAt, "lastSeenAt must not be null");
        long inactiveDays = Math.max(0L, Duration.between(lastSeenAt, clock.instant()).toDays());
        if (inactiveDays > properties.criticalDays()) {
            return InactivityBand.CRITICAL;
        }
        if (inactiveDays > properties.inactiveDays()) {
            return InactivityBand.INACTIVE;
        }
        if (inactiveDays > properties.warningDays()) {
            return InactivityBand.WARNING;
        }
        return InactivityBand.ACTIVE;
    }

    /** Resolve a data mais recente de visualização entre os registros de fontes da máquina. */
    public Instant resolveLatestSeenAt(Collection<SourceRecord> sourceRecords, Instant fallbackLastSeenAt) {
        Objects.requireNonNull(fallbackLastSeenAt, "fallbackLastSeenAt must not be null");
        if (sourceRecords == null || sourceRecords.isEmpty()) {
            return fallbackLastSeenAt;
        }
        return sourceRecords.stream()
                .map(SourceRecord::getLastSeenAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(fallbackLastSeenAt);
    }

    /** Classifica a faixa consolidada a partir dos registros de fontes da máquina. */
    public InactivityBand classifyFromRecords(Collection<SourceRecord> sourceRecords, Instant fallbackLastSeenAt) {
        return classify(resolveLatestSeenAt(sourceRecords, fallbackLastSeenAt));
    }
}
