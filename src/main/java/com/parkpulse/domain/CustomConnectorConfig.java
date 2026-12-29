package com.parkpulse.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Configuração persistida de um conector customizado criado via interface administrativa. */
@Entity
@Table(name = "custom_connectors")
public class CustomConnectorConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_key", nullable = false, unique = true, length = 48)
    private String sourceKey;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 32)
    private CustomConnectorCategory category;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Enumerated(EnumType.STRING)
    @Column(name = "protocol", nullable = false, length = 24)
    private CustomConnectorProtocol protocol;

    @Enumerated(EnumType.STRING)
    @Column(name = "auth_type", nullable = false, length = 32)
    private CustomConnectorAuthType authType;

    @Column(name = "external_url_template", length = 500)
    private String externalUrlTemplate;

    @Column(name = "connect_timeout_ms", nullable = false)
    private int connectTimeoutMs;

    @Column(name = "read_timeout_ms", nullable = false)
    private int readTimeoutMs;

    @Column(name = "trust_all_certs", nullable = false)
    private boolean trustAllCerts;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "protocol_config", nullable = false, columnDefinition = "jsonb")
    private String protocolConfig;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "auth_config", nullable = false, columnDefinition = "jsonb")
    private String authConfig;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "mapping_config", nullable = false, columnDefinition = "jsonb")
    private String mappingConfig;

    @Column(name = "encrypted_secrets", columnDefinition = "TEXT")
    private String encryptedSecrets;

    @Column(name = "alert_when_missing_in_connector", nullable = false)
    private boolean alertWhenMissingInConnector;

    @Column(name = "alert_when_missing_in_ad", nullable = false)
    private boolean alertWhenMissingInAd;

    @Column(name = "alert_when_disabled_in_ad_active_here", nullable = false)
    private boolean alertWhenDisabledInAdActiveHere;

    @Column(name = "create_machine_if_not_found", nullable = false)
    private boolean createMachineIfNotFound;

    @Column(name = "contribute_to_inactivity", nullable = false)
    private boolean contributeToInactivity;

    @Column(name = "prune_stale_records", nullable = false)
    private boolean pruneStaleRecords;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CustomConnectorConfig() {
    }

    /** Cria uma nova configuração de conector customizado. */
    public CustomConnectorConfig(String sourceKey, Instant now) {
        this.sourceKey = sourceKey;
        this.category = CustomConnectorCategory.OTHER;
        this.protocol = CustomConnectorProtocol.REST;
        this.authType = CustomConnectorAuthType.NONE;
        this.connectTimeoutMs = 5000;
        this.readTimeoutMs = 15000;
        this.protocolConfig = "{}";
        this.authConfig = "{}";
        this.mappingConfig = "{}";
        this.alertWhenMissingInAd = true;
        this.alertWhenDisabledInAdActiveHere = true;
        this.createMachineIfNotFound = true;
        this.contributeToInactivity = true;
        this.pruneStaleRecords = true;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Atualiza os metadados, configurações JSON e políticas de reconciliação/divergência. */
    public void updateSettings(
            String displayName,
            CustomConnectorCategory category,
            String description,
            boolean enabled,
            CustomConnectorProtocol protocol,
            CustomConnectorAuthType authType,
            String externalUrlTemplate,
            int connectTimeoutMs,
            int readTimeoutMs,
            boolean trustAllCerts,
            String protocolConfig,
            String authConfig,
            String mappingConfig,
            String encryptedSecrets,
            boolean alertWhenMissingInConnector,
            boolean alertWhenMissingInAd,
            boolean alertWhenDisabledInAdActiveHere,
            boolean createMachineIfNotFound,
            boolean contributeToInactivity,
            boolean pruneStaleRecords,
            Instant now) {
        this.displayName = displayName;
        this.category = category != null ? category : CustomConnectorCategory.OTHER;
        this.description = description;
        this.enabled = enabled;
        this.protocol = protocol;
        this.authType = authType != null ? authType : CustomConnectorAuthType.NONE;
        this.externalUrlTemplate = externalUrlTemplate;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.trustAllCerts = trustAllCerts;
        this.protocolConfig = (protocolConfig == null || protocolConfig.isBlank()) ? "{}" : protocolConfig;
        this.authConfig = (authConfig == null || authConfig.isBlank()) ? "{}" : authConfig;
        this.mappingConfig = (mappingConfig == null || mappingConfig.isBlank()) ? "{}" : mappingConfig;
        this.encryptedSecrets = encryptedSecrets;
        this.alertWhenMissingInConnector = alertWhenMissingInConnector;
        this.alertWhenMissingInAd = alertWhenMissingInAd;
        this.alertWhenDisabledInAdActiveHere = alertWhenDisabledInAdActiveHere;
        this.createMachineIfNotFound = createMachineIfNotFound;
        this.contributeToInactivity = contributeToInactivity;
        this.pruneStaleRecords = pruneStaleRecords;
        this.updatedAt = now;
    }

    /** Alterna o estado de habilitação do conector. */
    public void setEnabled(boolean enabled, Instant now) {
        this.enabled = enabled;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public String getSourceKey() { return sourceKey; }
    public String getDisplayName() { return displayName; }
    public CustomConnectorCategory getCategory() { return category; }
    public String getDescription() { return description; }
    public boolean isEnabled() { return enabled; }
    public CustomConnectorProtocol getProtocol() { return protocol; }
    public CustomConnectorAuthType getAuthType() { return authType; }
    public String getExternalUrlTemplate() { return externalUrlTemplate; }
    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public int getReadTimeoutMs() { return readTimeoutMs; }
    public boolean isTrustAllCerts() { return trustAllCerts; }
    public String getProtocolConfig() { return protocolConfig; }
    public String getAuthConfig() { return authConfig; }
    public String getMappingConfig() { return mappingConfig; }
    public String getEncryptedSecrets() { return encryptedSecrets; }
    public boolean isAlertWhenMissingInConnector() { return alertWhenMissingInConnector; }
    public boolean isAlertWhenMissingInAd() { return alertWhenMissingInAd; }
    public boolean isAlertWhenDisabledInAdActiveHere() { return alertWhenDisabledInAdActiveHere; }
    public boolean isCreateMachineIfNotFound() { return createMachineIfNotFound; }
    public boolean isContributeToInactivity() { return contributeToInactivity; }
    public boolean isPruneStaleRecords() { return pruneStaleRecords; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
