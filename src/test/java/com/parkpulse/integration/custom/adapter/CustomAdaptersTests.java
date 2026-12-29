package com.parkpulse.integration.custom.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.AuthConfig;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.FieldMappingConfig;
import com.parkpulse.integration.custom.LdapProtocolConfig;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.RestProtocolConfig;
import com.parkpulse.integration.custom.SqlProtocolConfig;
import com.parkpulse.integration.custom.WebSocketProtocolConfig;
import com.parkpulse.service.ReconciliationPolicy;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CustomAdaptersTests {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void sqlQuerySafetyValidatorShouldAllowSelectAndRejectWriteOrMultiStatements() {
        assertThat(SqlQuerySafetyValidator.validateReadOnlyQuery("SELECT hostname FROM machines"))
                .startsWith("SELECT");
        assertThat(SqlQuerySafetyValidator.validateReadOnlyQuery("WITH cte AS (SELECT 1) SELECT * FROM cte"))
                .startsWith("WITH");
        assertThatThrownBy(() -> SqlQuerySafetyValidator.validateReadOnlyQuery("DELETE FROM machines"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SqlQuerySafetyValidator.validateReadOnlyQuery("SELECT 1; DROP TABLE machines"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SqlQuerySafetyValidator.validateReadOnlyQuery("SELECT * FROM a WHERE x = 1;"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SqlQuerySafetyValidator.validateReadOnlyQuery("   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sqlAdapterShouldQueryReadOnlyH2Database() throws Exception {
        String url = "jdbc:h2:mem:custom_sql_test;DB_CLOSE_DELAY=-1";
        try (Connection conn = DriverManager.getConnection(url, "sa", "");
             Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS assets (hostname VARCHAR(64), os_name VARCHAR(64))");
            st.execute("DELETE FROM assets");
            st.execute("INSERT INTO assets VALUES ('PC-SQL-01', 'Ubuntu 24.04'), ('PC-SQL-02', 'Windows 11')");
        }

        SqlCustomConnectorAdapter adapter = new SqlCustomConnectorAdapter(objectMapper);
        CustomConnectorDefinition def = new CustomConnectorDefinition(
                1L, "CMDB_SQL", "CMDB SQL", CustomConnectorCategory.INVENTORY_ITSM, true,
                CustomConnectorProtocol.SQL, CustomConnectorAuthType.BASIC, 5000, 5000, false,
                RestProtocolConfig.empty(), LdapProtocolConfig.empty(),
                new SqlProtocolConfig("POSTGRESQL", "", 5432, "", url,
                        "SELECT hostname, os_name FROM assets ORDER BY hostname", 10, 100),
                WebSocketProtocolConfig.empty(),
                new AuthConfig("sa", "", "HEADER", "", "", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""),
                FieldMappingConfig.empty(),
                Map.of("password", ""), true, ReconciliationPolicy.DEFAULT);

        List<RawAssetRecord> records = adapter.fetchRecords(def, 1);
        assertThat(records).hasSize(1);
        assertThat(records.get(0).fields().get("HOSTNAME")).isEqualTo("PC-SQL-01");

        assertThat(adapter.buildJdbcUrl(new SqlProtocolConfig("MYSQL", "h", 3306, "db", "", "SELECT 1", 10, 10)))
                .isEqualTo("jdbc:mysql://h:3306/db");
        assertThat(adapter.buildJdbcUrl(new SqlProtocolConfig("MARIADB", "h", 0, "db", "", "SELECT 1", 10, 10)))
                .isEqualTo("jdbc:mariadb://h:3306/db");
        assertThat(adapter.buildJdbcUrl(new SqlProtocolConfig("SQLSERVER", "h", 0, "db", "", "SELECT 1", 10, 10)))
                .startsWith("jdbc:sqlserver://h:1433;databaseName=db");
    }

    @Test
    void restAdapterShouldPaginateAndResolveSessionLoginAuth() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        AtomicInteger logoutCalls = new AtomicInteger(0);
        server.createContext("/login", ex -> {
            byte[] resp = "{\"session_token\":\"tok-123\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        server.createContext("/logout", ex -> {
            logoutCalls.incrementAndGet();
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.createContext("/devices", ex -> {
            String auth = ex.getRequestHeaders().getFirst("Session-Token");
            if (!"tok-123".equals(auth)) {
                ex.sendResponseHeaders(401, -1);
                ex.close();
                return;
            }
            String q = ex.getRequestURI().getQuery();
            String json = (q != null && q.contains("page=2"))
                    ? "{\"items\":[{\"hostname\":\"PC-REST-02\"}]}"
                    : "{\"items\":[{\"hostname\":\"PC-REST-01\"},{\"hostname\":\"PC-REST-00\"}]}";
            byte[] resp = json.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            String base = "http://127.0.0.1:" + port;
            RestCustomConnectorAdapter adapter = new RestCustomConnectorAdapter(
                    objectMapper, new RestAuthResolver(objectMapper));
            CustomConnectorDefinition def = new CustomConnectorDefinition(
                    2L, "EDR_REST", "EDR REST", CustomConnectorCategory.EDR_ANTIVIRUS, true,
                    CustomConnectorProtocol.REST, CustomConnectorAuthType.SESSION_LOGIN, 5000, 5000, false,
                    new RestProtocolConfig(base, "/devices", "GET", Map.of(), Map.of(), "",
                            "PAGE_NUMBER", "page", "size", 1, "", "", "", false, "", 2, 5),
                    LdapProtocolConfig.empty(), SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                    new AuthConfig("admin", "", "HEADER", "", "", "", "BODY",
                            base + "/login", "POST", Map.of(), "{\"u\":\"{{username}}\",\"p\":\"{{password}}\"}",
                            "$.session_token", "Session-Token", base + "/logout", ""),
                    new FieldMappingConfig("$.items", "hostname", "", "", "", "", "", "", "",
                            "ISO_8601", "", "UTC", Map.of(), "", ""),
                    Map.of("password", "secret"), true, ReconciliationPolicy.DEFAULT);

            List<RawAssetRecord> records = adapter.fetchRecords(def, 0);
            assertThat(records).hasSize(3);
            assertThat(logoutCalls.get()).isEqualTo(1);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void ldapAndWebSocketAdaptersShouldValidateInvalidUrls() {
        LdapCustomConnectorAdapter ldap = new LdapCustomConnectorAdapter(objectMapper);
        CustomConnectorDefinition badLdap = new CustomConnectorDefinition(
                3L, "BAD_LDAP", "Bad LDAP", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.LDAP, CustomConnectorAuthType.NONE, 5000, 5000, false,
                RestProtocolConfig.empty(),
                new LdapProtocolConfig("http://invalid", "dc=a", "(objectClass=*)", "SUBTREE", 10),
                SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, ReconciliationPolicy.DEFAULT);
        assertThatThrownBy(() -> ldap.fetchRecords(badLdap, 0)).isInstanceOf(IllegalArgumentException.class);

        WebSocketCustomConnectorAdapter ws = new WebSocketCustomConnectorAdapter(objectMapper);
        CustomConnectorDefinition badWs = new CustomConnectorDefinition(
                4L, "BAD_WS", "Bad WS", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.WEBSOCKET, CustomConnectorAuthType.NONE, 5000, 5000, false,
                RestProtocolConfig.empty(), LdapProtocolConfig.empty(), SqlProtocolConfig.empty(),
                new WebSocketProtocolConfig("http://invalid", "{}", "", ""),
                AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, ReconciliationPolicy.DEFAULT);
        assertThatThrownBy(() -> ws.fetchRecords(badWs, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
