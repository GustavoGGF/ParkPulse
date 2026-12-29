package com.parkpulse.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.AuthConfig;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.FieldMappingConfig;
import com.parkpulse.integration.custom.LdapProtocolConfig;
import com.parkpulse.integration.custom.RestProtocolConfig;
import com.parkpulse.integration.custom.SqlProtocolConfig;
import com.parkpulse.integration.custom.WebSocketProtocolConfig;
import com.parkpulse.web.CustomConnectorForm;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Converte bidirecionalmente entre {@link CustomConnectorForm}, configurações JSON e {@link CustomConnectorDefinition}. */
@Component
public class CustomConnectorFormMapper {

    private final ObjectMapper objectMapper;

    public CustomConnectorFormMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Converte a entidade persistida em formulário (sem expor segredos descriptografados). */
    public CustomConnectorForm toForm(CustomConnectorConfig entity) {
        CustomConnectorForm form = new CustomConnectorForm();
        form.setId(entity.getId());
        form.setSourceKey(entity.getSourceKey());
        form.setDisplayName(entity.getDisplayName());
        form.setCategory(entity.getCategory());
        form.setDescription(entity.getDescription());
        form.setEnabled(entity.isEnabled());
        form.setProtocol(entity.getProtocol());
        form.setAuthType(entity.getAuthType());
        form.setExternalUrlTemplate(entity.getExternalUrlTemplate());
        form.setConnectTimeoutMs(entity.getConnectTimeoutMs());
        form.setReadTimeoutMs(entity.getReadTimeoutMs());
        form.setTrustAllCerts(entity.isTrustAllCerts());

        if (entity.getProtocol() == CustomConnectorProtocol.REST) {
            RestProtocolConfig rest = readJson(entity.getProtocolConfig(), RestProtocolConfig.class, RestProtocolConfig.empty());
            form.setRestBaseUrl(rest.baseUrl());
            form.setRestEndpointPath(rest.endpointPath());
            form.setRestHttpMethod(rest.httpMethod());
            form.setRestQueryParamsText(formatKeyValueLines(rest.queryParams()));
            form.setRestHeadersText(formatKeyValueLines(rest.headers()));
            form.setRestRequestBody(rest.requestBody());
            form.setRestPaginationType(rest.paginationType());
            form.setRestPageParam(rest.pageParam());
            form.setRestSizeParam(rest.sizeParam());
            form.setRestStartPage(rest.startPage());
            form.setRestOffsetParam(rest.offsetParam());
            form.setRestCursorPath(rest.cursorPath());
            form.setRestCursorParam(rest.cursorParam());
            form.setRestCursorInHeader(rest.cursorInHeader());
            form.setRestNextUrlPath(rest.nextUrlPath());
            form.setRestPageSize(rest.pageSize());
            form.setRestMaxPages(rest.maxPages());
        } else if (entity.getProtocol() == CustomConnectorProtocol.LDAP) {
            LdapProtocolConfig ldap = readJson(entity.getProtocolConfig(), LdapProtocolConfig.class, LdapProtocolConfig.empty());
            form.setLdapUrl(ldap.ldapUrl());
            form.setLdapBaseDn(ldap.baseDn());
            form.setLdapSearchFilter(ldap.searchFilter());
            form.setLdapSearchScope(ldap.searchScope());
            form.setLdapPageSize(ldap.pageSize());
        } else if (entity.getProtocol() == CustomConnectorProtocol.SQL) {
            SqlProtocolConfig sql = readJson(entity.getProtocolConfig(), SqlProtocolConfig.class, SqlProtocolConfig.empty());
            form.setSqlDbEngine(sql.dbEngine());
            form.setSqlHost(sql.host());
            form.setSqlPort(sql.port());
            form.setSqlDatabaseName(sql.databaseName());
            form.setSqlCustomJdbcUrl(sql.customJdbcUrl());
            form.setSqlQuery(sql.sqlQuery());
            form.setSqlQueryTimeoutSeconds(sql.queryTimeoutSeconds());
            form.setSqlMaxRows(sql.maxRows());
        } else if (entity.getProtocol() == CustomConnectorProtocol.WEBSOCKET) {
            WebSocketProtocolConfig ws = readJson(entity.getProtocolConfig(), WebSocketProtocolConfig.class, WebSocketProtocolConfig.empty());
            form.setWsUrl(ws.wsUrl());
            form.setWsRequestMessage(ws.requestMessage());
            form.setWsResponseMatchField(ws.responseMatchField());
            form.setWsResponseMatchValue(ws.responseMatchValue());
        }

        AuthConfig auth = readJson(entity.getAuthConfig(), AuthConfig.class, AuthConfig.empty());
        form.setAuthUsername(auth.username());
        form.setAuthApiKeyName(auth.apiKeyName());
        form.setAuthApiKeyLocation(auth.apiKeyLocation());
        form.setAuthTokenUrl(auth.tokenUrl());
        form.setAuthClientId(auth.clientId());
        form.setAuthScope(auth.scope());
        form.setAuthOauthPlacement(auth.oauthCredentialPlacement());
        form.setAuthLoginUrl(auth.loginUrl());
        form.setAuthLoginMethod(auth.loginMethod());
        form.setAuthLoginHeadersText(formatKeyValueLines(auth.loginHeaders()));
        form.setAuthLoginBodyTemplate(auth.loginBodyTemplate());
        form.setAuthLoginTokenJsonPath(auth.loginTokenJsonPath());
        form.setAuthSessionHeaderName(auth.sessionHeaderName());
        form.setAuthLogoutUrl(auth.logoutUrl());
        form.setAuthBindDn(auth.bindDn());

        FieldMappingConfig map = readJson(entity.getMappingConfig(), FieldMappingConfig.class, FieldMappingConfig.empty());
        form.setMapItemsPath(map.itemsPath());
        form.setMapHostnameField(map.hostnameField());
        form.setMapFqdnField(map.fqdnField());
        form.setMapSerialNumberField(map.serialNumberField());
        form.setMapMacAddressField(map.macAddressField());
        form.setMapOperatingSystemField(map.operatingSystemField());
        form.setMapSourceStatusField(map.sourceStatusField());
        form.setMapLastSeenAtField(map.lastSeenAtField());
        form.setMapExternalIdField(map.externalIdField());
        form.setMapLastSeenAtFormat(map.lastSeenAtFormat());
        form.setMapCustomDatePattern(map.customDatePattern());
        form.setMapTimezone(map.timezone());
        form.setMapStatusMappingText(formatKeyValueLines(map.statusMapping()));
        form.setMapFilterField(map.filterField());
        form.setMapFilterEqualsValue(map.filterEqualsValue());

        form.setAlertWhenMissingInConnector(entity.isAlertWhenMissingInConnector());
        form.setAlertWhenMissingInAd(entity.isAlertWhenMissingInAd());
        form.setAlertWhenDisabledInAdActiveHere(entity.isAlertWhenDisabledInAdActiveHere());
        form.setCreateMachineIfNotFound(entity.isCreateMachineIfNotFound());
        form.setContributeToInactivity(entity.isContributeToInactivity());
        form.setPruneStaleRecords(entity.isPruneStaleRecords());
        return form;
    }

    /** Serializa as configurações do protocolo selecionado em JSON. */
    public String serializeProtocolConfig(CustomConnectorForm form) {
        Object config = switch (form.getProtocol()) {
            case REST -> buildRestConfig(form);
            case LDAP -> buildLdapConfig(form);
            case SQL -> buildSqlConfig(form);
            case WEBSOCKET -> buildWebSocketConfig(form);
        };
        return writeJson(config);
    }

    public String serializeAuthConfig(CustomConnectorForm form) {
        return writeJson(buildAuthConfig(form));
    }

    public String serializeMappingConfig(CustomConnectorForm form) {
        return writeJson(buildMappingConfig(form));
    }

    /** Extrai segredos informados no formulário preservando valores existentes quando campos vêm em branco. */
    public Map<String, String> mergeSecrets(CustomConnectorForm form, Map<String, String> existing) {
        Map<String, String> merged = new LinkedHashMap<>(existing != null ? existing : Map.of());
        putIfNotBlank(merged, "password", form.getAuthPassword());
        putIfNotBlank(merged, "token", form.getAuthToken());
        putIfNotBlank(merged, "apiKeyValue", form.getAuthApiKeyValue());
        putIfNotBlank(merged, "clientSecret", form.getAuthClientSecret());
        putIfNotBlank(merged, "oauthPassword", form.getAuthOauthPassword());
        putIfNotBlank(merged, "authMessage", form.getAuthWsMessage());
        return merged;
    }

    /** Constrói uma definição transitória em memória para teste/pré-visualização a partir do formulário. */
    public CustomConnectorDefinition toDefinition(CustomConnectorForm form, Map<String, String> secrets) {
        String key = form.getSourceKey() == null ? "PREVIEW" : form.getSourceKey().trim().toUpperCase(Locale.ROOT);
        return new CustomConnectorDefinition(
                form.getId(),
                key.isEmpty() ? "PREVIEW" : key,
                form.getDisplayName(),
                form.getCategory(),
                form.isEnabled(),
                form.getProtocol(),
                form.getAuthType(),
                form.getConnectTimeoutMs(),
                form.getReadTimeoutMs(),
                form.isTrustAllCerts(),
                buildRestConfig(form),
                buildLdapConfig(form),
                buildSqlConfig(form),
                buildWebSocketConfig(form),
                buildAuthConfig(form),
                buildMappingConfig(form),
                secrets,
                form.isPruneStaleRecords(),
                new ReconciliationPolicy(form.isCreateMachineIfNotFound(), form.isContributeToInactivity()));
    }

    private RestProtocolConfig buildRestConfig(CustomConnectorForm f) {
        return new RestProtocolConfig(
                f.getRestBaseUrl(), f.getRestEndpointPath(), f.getRestHttpMethod(),
                parseKeyValueLines(f.getRestQueryParamsText()), parseKeyValueLines(f.getRestHeadersText()),
                f.getRestRequestBody(), f.getRestPaginationType(), f.getRestPageParam(),
                f.getRestSizeParam(), f.getRestStartPage(), f.getRestOffsetParam(),
                f.getRestCursorPath(), f.getRestCursorParam(), f.isRestCursorInHeader(),
                f.getRestNextUrlPath(), f.getRestPageSize(), f.getRestMaxPages());
    }

    private LdapProtocolConfig buildLdapConfig(CustomConnectorForm f) {
        return new LdapProtocolConfig(
                f.getLdapUrl(), f.getLdapBaseDn(), f.getLdapSearchFilter(), f.getLdapSearchScope(), f.getLdapPageSize());
    }

    private SqlProtocolConfig buildSqlConfig(CustomConnectorForm f) {
        return new SqlProtocolConfig(
                f.getSqlDbEngine(), f.getSqlHost(), f.getSqlPort(), f.getSqlDatabaseName(),
                f.getSqlCustomJdbcUrl(), f.getSqlQuery(), f.getSqlQueryTimeoutSeconds(), f.getSqlMaxRows());
    }

    private WebSocketProtocolConfig buildWebSocketConfig(CustomConnectorForm f) {
        return new WebSocketProtocolConfig(
                f.getWsUrl(), f.getWsRequestMessage(), f.getWsResponseMatchField(), f.getWsResponseMatchValue());
    }

    private AuthConfig buildAuthConfig(CustomConnectorForm f) {
        return new AuthConfig(
                f.getAuthUsername(), f.getAuthApiKeyName(), f.getAuthApiKeyLocation(),
                f.getAuthTokenUrl(), f.getAuthClientId(), f.getAuthScope(),
                f.getAuthOauthPlacement(), f.getAuthLoginUrl(), f.getAuthLoginMethod(),
                parseKeyValueLines(f.getAuthLoginHeadersText()), f.getAuthLoginBodyTemplate(),
                f.getAuthLoginTokenJsonPath(), f.getAuthSessionHeaderName(), f.getAuthLogoutUrl(),
                f.getAuthBindDn());
    }

    private FieldMappingConfig buildMappingConfig(CustomConnectorForm f) {
        return new FieldMappingConfig(
                f.getMapItemsPath(), f.getMapHostnameField(), f.getMapFqdnField(),
                f.getMapSerialNumberField(), f.getMapMacAddressField(), f.getMapOperatingSystemField(),
                f.getMapSourceStatusField(), f.getMapLastSeenAtField(), f.getMapExternalIdField(),
                f.getMapLastSeenAtFormat(), f.getMapCustomDatePattern(), f.getMapTimezone(),
                parseKeyValueLines(f.getMapStatusMappingText()), f.getMapFilterField(), f.getMapFilterEqualsValue());
    }

    static Map<String, String> parseKeyValueLines(String text) {
        Map<String, String> map = new LinkedHashMap<>();
        if (text == null || text.isBlank()) {
            return map;
        }
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int sep = trimmed.indexOf('=');
            if (sep <= 0) {
                sep = trimmed.indexOf(':');
            }
            if (sep > 0) {
                String k = trimmed.substring(0, sep).trim();
                String v = trimmed.substring(sep + 1).trim();
                if (!k.isEmpty()) {
                    map.put(k, v);
                }
            }
        }
        return map;
    }

    static String formatKeyValueLines(Map<String, String> map) {
        if (map == null || map.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        map.forEach((k, v) -> {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(k).append('=').append(v == null ? "" : v);
        });
        return sb.toString();
    }

    private static void putIfNotBlank(Map<String, String> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize custom connector config", ex);
        }
    }

    private <T> T readJson(String json, Class<T> type, T fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            T parsed = objectMapper.readValue(json, type);
            return parsed != null ? parsed : fallback;
        } catch (Exception ex) {
            return fallback;
        }
    }
}
