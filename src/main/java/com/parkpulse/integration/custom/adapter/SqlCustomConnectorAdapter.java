package com.parkpulse.integration.custom.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.CustomConnectorAdapter;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.SqlProtocolConfig;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Adapter somente leitura para coleta de ativos em bancos SQL (PostgreSQL, MySQL/MariaDB, SQL Server). */
@Component
public class SqlCustomConnectorAdapter implements CustomConnectorAdapter {

    private final ObjectMapper objectMapper;

    public SqlCustomConnectorAdapter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public CustomConnectorProtocol protocol() {
        return CustomConnectorProtocol.SQL;
    }

    /** Executa consulta {@code SELECT} em conexão read-only respeitando timeout e limite de linhas. */
    @Override
    public List<RawAssetRecord> fetchRecords(CustomConnectorDefinition definition, int maxItemsOverride) {
        SqlProtocolConfig config = definition.sqlConfig() != null ? definition.sqlConfig() : SqlProtocolConfig.empty();
        String query = SqlQuerySafetyValidator.validateReadOnlyQuery(config.sqlQuery());
        String jdbcUrl = buildJdbcUrl(config);
        String username = definition.authConfig().username();
        String password = definition.secret("password");

        int effectiveMaxRows = maxItemsOverride > 0
                ? Math.min(maxItemsOverride, config.maxRows())
                : config.maxRows();

        DriverManager.setLoginTimeout(Math.max(1, definition.connectTimeoutMs() / 1000));
        try (Connection connection = DriverManager.getConnection(jdbcUrl, username, password)) {
            connection.setReadOnly(true);
            try (Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(config.queryTimeoutSeconds());
                statement.setMaxRows(effectiveMaxRows);
                try (ResultSet rs = statement.executeQuery(query)) {
                    return extractRows(rs, effectiveMaxRows);
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("SQL connector query failed: " + ex.getMessage(), ex);
        }
    }

    String buildJdbcUrl(SqlProtocolConfig config) {
        if (config.customJdbcUrl() != null && !config.customJdbcUrl().isBlank()) {
            String url = config.customJdbcUrl().trim();
            if (!url.startsWith("jdbc:")) {
                throw new IllegalArgumentException("Custom JDBC URL must start with jdbc:");
            }
            return url;
        }
        String host = requireNonBlank(config.host(), "SQL host");
        String db = requireNonBlank(config.databaseName(), "SQL databaseName");
        return switch (config.dbEngine()) {
            case "MYSQL" -> "jdbc:mysql://" + host + ":" + (config.port() > 0 ? config.port() : 3306) + "/" + db;
            case "MARIADB" -> "jdbc:mariadb://" + host + ":" + (config.port() > 0 ? config.port() : 3306) + "/" + db;
            case "SQLSERVER" -> "jdbc:sqlserver://" + host + ":" + (config.port() > 0 ? config.port() : 1433)
                    + ";databaseName=" + db + ";encrypt=true;trustServerCertificate=true";
            default -> "jdbc:postgresql://" + host + ":" + (config.port() > 0 ? config.port() : 5432) + "/" + db;
        };
    }

    private List<RawAssetRecord> extractRows(ResultSet rs, int maxRows) throws Exception {
        ResultSetMetaData meta = rs.getMetaData();
        int columnCount = meta.getColumnCount();
        List<RawAssetRecord> records = new ArrayList<>();
        while (rs.next() && records.size() < maxRows) {
            Map<String, Object> fields = new LinkedHashMap<>();
            for (int i = 1; i <= columnCount; i++) {
                String label = meta.getColumnLabel(i);
                Object value = rs.getObject(i);
                fields.put(label, value != null ? value.toString() : null);
            }
            records.add(new RawAssetRecord(fields, objectMapper.writeValueAsString(fields)));
        }
        return records;
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }
}
