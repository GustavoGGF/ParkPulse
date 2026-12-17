package com.parkpulse.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Configuração de beans utilitários de infraestrutura da aplicação. */
@Configuration
public class ClockConfig {

    /** Fornece um relógio UTC padrão para injeção determinística nos serviços. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
