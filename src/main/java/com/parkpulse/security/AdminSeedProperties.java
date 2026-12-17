package com.parkpulse.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Propriedades de configuração do usuário administrador padrão inicial. */
@ConfigurationProperties(prefix = "parkpulse.security.admin")
public record AdminSeedProperties(String username, String initialPassword) {
}
