package com.parkpulse.integration.config;

import java.util.List;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Propriedades de configuração da orquestração Apache Camel (agendamento, retentativas e fontes extras).
 */
@ConfigurationProperties(prefix = "parkpulse.sync")
public record SyncOrchestrationProperties(
        Schedule schedule,
        Retry retry,
        List<String> extraSourceEndpoints) {

    /** Valida e normaliza as configurações de orquestração de sincronização. */
    public SyncOrchestrationProperties {
        schedule = Objects.requireNonNullElseGet(schedule, () -> new Schedule(false, 900_000L, 10_000L));
        retry = Objects.requireNonNullElseGet(retry, () -> new Retry(3, 1_000L, 2.0, 10_000L));
        extraSourceEndpoints = extraSourceEndpoints == null
                ? List.of()
                : extraSourceEndpoints.stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(uri -> !uri.isEmpty())
                        .distinct()
                        .toList();
    }

    /** Configuração do gatilho periódico (Timer) de sincronização. */
    public record Schedule(boolean enabled, long periodMs, long delayMs) {

        /** Valida os intervalos do agendamento Camel Timer. */
        public Schedule {
            if (periodMs <= 0) {
                throw new IllegalArgumentException("periodMs must be greater than 0");
            }
            if (delayMs < 0) {
                throw new IllegalArgumentException("delayMs must be greater than or equal to 0");
            }
        }
    }

    /** Configuração de retentativas e backoff exponencial para o Dead Letter Channel. */
    public record Retry(
            int maximumRedeliveries,
            long redeliveryDelayMs,
            double backOffMultiplier,
            long maximumRedeliveryDelayMs) {

        /** Valida os parâmetros de retentativa e backoff exponencial. */
        public Retry {
            if (maximumRedeliveries < 0) {
                throw new IllegalArgumentException("maximumRedeliveries must be greater than or equal to 0");
            }
            if (redeliveryDelayMs < 0) {
                throw new IllegalArgumentException("redeliveryDelayMs must be greater than or equal to 0");
            }
            if (backOffMultiplier < 1.0) {
                throw new IllegalArgumentException("backOffMultiplier must be greater than or equal to 1.0");
            }
            if (maximumRedeliveryDelayMs < redeliveryDelayMs) {
                throw new IllegalArgumentException(
                        "maximumRedeliveryDelayMs must be greater than or equal to redeliveryDelayMs");
            }
        }
    }
}
