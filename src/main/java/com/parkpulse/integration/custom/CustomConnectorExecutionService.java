package com.parkpulse.integration.custom;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.mapping.UniversalAssetSnapshotMapper;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.service.ReconciliationPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Serviço responsável por carregar definições de runtime, executar adapters e mapear {@link AssetSnapshot}. */
@Service
public class CustomConnectorExecutionService {

    private static final TypeReference<Map<String, String>> STRING_MAP_TYPE = new TypeReference<>() {
    };

    private final CustomConnectorConfigRepository configRepository;
    private final CustomConnectorAdapterRegistry adapterRegistry;
    private final UniversalAssetSnapshotMapper snapshotMapper;
    private final SecretCipherService secretCipherService;
    private final ObjectMapper objectMapper;

    public CustomConnectorExecutionService(
            CustomConnectorConfigRepository configRepository,
            CustomConnectorAdapterRegistry adapterRegistry,
            UniversalAssetSnapshotMapper snapshotMapper,
            SecretCipherService secretCipherService,
            ObjectMapper objectMapper) {
        this.configRepository = configRepository;
        this.adapterRegistry = adapterRegistry;
        this.snapshotMapper = snapshotMapper;
        this.secretCipherService = secretCipherService;
        this.objectMapper = objectMapper;
    }

    /** Resultado de uma execução completa de coleta customizada. */
    public record ExecutionResult(
            CustomConnectorDefinition definition,
            List<AssetSnapshot> snapshots) {
    }

    /** Executa a coleta e o mapeamento de um conector customizado habilitado pela sua chave. */
    public ExecutionResult executeBySourceKey(String sourceKey) {
        CustomConnectorConfig entity = configRepository.findBySourceKey(sourceKey)
                .orElseThrow(() -> new IllegalArgumentException("Custom connector not found: " + sourceKey));
        CustomConnectorDefinition definition = toDefinition(entity);
        CustomConnectorAdapter adapter = adapterRegistry.getAdapter(definition.protocol());
        List<RawAssetRecord> rawRecords = adapter.fetchRecords(definition, 0);
        List<AssetSnapshot> snapshots = new ArrayList<>();
        for (RawAssetRecord raw : rawRecords) {
            snapshotMapper.map(definition.sourceKey(), raw, definition.mappingConfig())
                    .ifPresent(snapshots::add);
        }
        return new ExecutionResult(definition, snapshots);
    }

    /** Converte a entidade persistida em definição imutável de runtime com segredos descriptografados. */
    public CustomConnectorDefinition toDefinition(CustomConnectorConfig entity) {
        RestProtocolConfig restConfig = RestProtocolConfig.empty();
        LdapProtocolConfig ldapConfig = LdapProtocolConfig.empty();
        SqlProtocolConfig sqlConfig = SqlProtocolConfig.empty();
        WebSocketProtocolConfig wsConfig = WebSocketProtocolConfig.empty();

        if (entity.getProtocol() == CustomConnectorProtocol.REST) {
            restConfig = readJson(entity.getProtocolConfig(), RestProtocolConfig.class, restConfig);
        } else if (entity.getProtocol() == CustomConnectorProtocol.LDAP) {
            ldapConfig = readJson(entity.getProtocolConfig(), LdapProtocolConfig.class, ldapConfig);
        } else if (entity.getProtocol() == CustomConnectorProtocol.SQL) {
            sqlConfig = readJson(entity.getProtocolConfig(), SqlProtocolConfig.class, sqlConfig);
        } else if (entity.getProtocol() == CustomConnectorProtocol.WEBSOCKET) {
            wsConfig = readJson(entity.getProtocolConfig(), WebSocketProtocolConfig.class, wsConfig);
        }

        AuthConfig authConfig = readJson(entity.getAuthConfig(), AuthConfig.class, AuthConfig.empty());
        FieldMappingConfig mappingConfig =
                readJson(entity.getMappingConfig(), FieldMappingConfig.class, FieldMappingConfig.empty());
        Map<String, String> secrets = decryptSecrets(entity.getEncryptedSecrets());
        ReconciliationPolicy policy = new ReconciliationPolicy(
                entity.isCreateMachineIfNotFound(), entity.isContributeToInactivity());

        return new CustomConnectorDefinition(
                entity.getId(),
                entity.getSourceKey(),
                entity.getDisplayName(),
                entity.getCategory(),
                entity.isEnabled(),
                entity.getProtocol(),
                entity.getAuthType(),
                entity.getConnectTimeoutMs(),
                entity.getReadTimeoutMs(),
                entity.isTrustAllCerts(),
                restConfig,
                ldapConfig,
                sqlConfig,
                wsConfig,
                authConfig,
                mappingConfig,
                secrets,
                entity.isPruneStaleRecords(),
                policy);
    }

    /** Descriptografa o mapa de segredos persistido no banco. */
    public Map<String, String> decryptSecrets(String encryptedSecrets) {
        if (encryptedSecrets == null || encryptedSecrets.isBlank()) {
            return Map.of();
        }
        String decryptedJson = secretCipherService.decrypt(encryptedSecrets);
        if (decryptedJson == null || decryptedJson.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(decryptedJson, STRING_MAP_TYPE);
            return parsed == null ? Map.of() : parsed;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to deserialize decrypted connector secrets", ex);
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
