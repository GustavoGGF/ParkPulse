package com.parkpulse.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Propriedades de observabilidade para exportação de métricas Prometheus. */
@ConfigurationProperties(prefix = "parkpulse.observability")
public record ObservabilityProperties(
        String prometheusScrapeToken,
        boolean prometheusPublic,
        long metricsCacheTtlSeconds) {

    public ObservabilityProperties {
        prometheusScrapeToken = prometheusScrapeToken == null ? "" : prometheusScrapeToken.trim();
        metricsCacheTtlSeconds = metricsCacheTtlSeconds <= 0 ? 30L : metricsCacheTtlSeconds;
    }
}
