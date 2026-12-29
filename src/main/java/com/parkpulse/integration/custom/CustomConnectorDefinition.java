package com.parkpulse.integration.custom;

import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.service.ReconciliationPolicy;
import java.util.Map;

/** Definição imutável de runtime de um conector customizado já com segredos descriptografados. */
public record CustomConnectorDefinition(
        Long id,
        String sourceKey,
        String displayName,
        CustomConnectorCategory category,
        boolean enabled,
        CustomConnectorProtocol protocol,
        CustomConnectorAuthType authType,
        int connectTimeoutMs,
        int readTimeoutMs,
        boolean trustAllCerts,
        RestProtocolConfig restConfig,
        LdapProtocolConfig ldapConfig,
        SqlProtocolConfig sqlConfig,
        WebSocketProtocolConfig webSocketConfig,
        AuthConfig authConfig,
        FieldMappingConfig mappingConfig,
        Map<String, String> secrets,
        boolean pruneStaleRecords,
        ReconciliationPolicy reconciliationPolicy) {

    public CustomConnectorDefinition {
        secrets = secrets == null ? Map.of() : Map.copyOf(secrets);
        reconciliationPolicy = reconciliationPolicy == null ? ReconciliationPolicy.DEFAULT : reconciliationPolicy;
        authConfig = authConfig == null ? AuthConfig.empty() : authConfig;
        mappingConfig = mappingConfig == null ? FieldMappingConfig.empty() : mappingConfig;
    }

    /** Retorna um segredo pelo nome ou string vazia quando ausente. */
    public String secret(String key) {
        String value = secrets.get(key);
        return value == null ? "" : value;
    }
}
