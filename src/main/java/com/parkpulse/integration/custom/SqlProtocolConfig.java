package com.parkpulse.integration.custom;

/** Configurações específicas do protocolo SQL somente leitura. */
public record SqlProtocolConfig(
        String dbEngine,
        String host,
        int port,
        String databaseName,
        String customJdbcUrl,
        String sqlQuery,
        int queryTimeoutSeconds,
        int maxRows) {

    public SqlProtocolConfig {
        dbEngine = (dbEngine == null || dbEngine.isBlank()) ? "POSTGRESQL" : dbEngine.trim().toUpperCase();
        queryTimeoutSeconds = queryTimeoutSeconds <= 0 ? 30 : Math.min(queryTimeoutSeconds, 300);
        maxRows = maxRows <= 0 ? 10000 : Math.min(maxRows, 100000);
    }

    public static SqlProtocolConfig empty() {
        return new SqlProtocolConfig("POSTGRESQL", "", 5432, "", "", "", 30, 10000);
    }
}
