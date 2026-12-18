package com.parkpulse.integration.ad;

/**
 * Parâmetros imutáveis de conexão LDAP/AD utilizados em tempo de execução e nos testes de conexão.
 */
public record AdConnectionSettings(
        String ldapUrl,
        String baseDn,
        String bindDn,
        String bindPassword,
        String searchFilter,
        int connectionTimeoutMs,
        int readTimeoutMs,
        int pageSize) {
}
