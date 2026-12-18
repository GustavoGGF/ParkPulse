package com.parkpulse.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Propriedades de configuração dos limiares de detecção de divergências.
 */
@ConfigurationProperties(prefix = "parkpulse.divergence")
public record DivergenceProperties(int dnsStaleDays) {

    public DivergenceProperties {
        if (dnsStaleDays <= 0) {
            throw new IllegalArgumentException("dnsStaleDays must be greater than 0");
        }
    }
}
