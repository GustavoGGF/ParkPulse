package com.parkpulse.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Propriedades de configuração dos limiares (em dias) para classificação de faixas de inatividade.
 */
@ConfigurationProperties(prefix = "parkpulse.inactivity")
public record InactivityProperties(int warningDays, int inactiveDays, int criticalDays) {

    public InactivityProperties {
        if (warningDays <= 0) {
            throw new IllegalArgumentException("warningDays must be greater than 0");
        }
        if (inactiveDays <= warningDays) {
            throw new IllegalArgumentException("inactiveDays must be greater than warningDays");
        }
        if (criticalDays <= inactiveDays) {
            throw new IllegalArgumentException("criticalDays must be greater than inactiveDays");
        }
    }
}
