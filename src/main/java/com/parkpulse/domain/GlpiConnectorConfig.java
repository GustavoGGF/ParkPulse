package com.parkpulse.domain;

import com.parkpulse.integration.glpi.GlpiApiVersion;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Configuração persistida do conector GLPI (REST API) gerenciada pela interface administrativa.
 */
@Entity
@Table(name = "glpi_connector_config")
public class GlpiConnectorConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Enumerated(EnumType.STRING)
    @Column(name = "api_version", nullable = false, length = 10)
    private GlpiApiVersion apiVersion = GlpiApiVersion.V1;

    @Column(name = "base_url", nullable = false, length = 512)
    private String baseUrl;

    @Column(name = "app_token_encrypted")
    private String appTokenEncrypted;

    @Column(name = "user_token_encrypted")
    private String userTokenEncrypted;

    @Column(name = "oauth_client_id", length = 255)
    private String oauthClientId;

    @Column(name = "oauth_client_secret_encrypted")
    private String oauthClientSecretEncrypted;

    @Column(name = "oauth_username", length = 255)
    private String oauthUsername;

    @Column(name = "oauth_password_encrypted")
    private String oauthPasswordEncrypted;

    @Column(name = "oauth_scope", length = 128)
    private String oauthScope = "api";

    @Column(name = "page_size", nullable = false)
    private int pageSize = 200;

    @Column(name = "connect_timeout_ms", nullable = false)
    private int connectTimeoutMs = 5000;

    @Column(name = "read_timeout_ms", nullable = false)
    private int readTimeoutMs = 15000;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GlpiConnectorConfig() {
    }

    public GlpiConnectorConfig(
            boolean enabled,
            GlpiApiVersion apiVersion,
            String baseUrl,
            String appTokenEncrypted,
            String userTokenEncrypted,
            String oauthClientId,
            String oauthClientSecretEncrypted,
            String oauthUsername,
            String oauthPasswordEncrypted,
            String oauthScope,
            int pageSize,
            int connectTimeoutMs,
            int readTimeoutMs,
            Instant updatedAt) {
        this.enabled = enabled;
        this.apiVersion = apiVersion == null ? GlpiApiVersion.V1 : apiVersion;
        this.baseUrl = baseUrl;
        this.appTokenEncrypted = appTokenEncrypted;
        this.userTokenEncrypted = userTokenEncrypted;
        this.oauthClientId = oauthClientId;
        this.oauthClientSecretEncrypted = oauthClientSecretEncrypted;
        this.oauthUsername = oauthUsername;
        this.oauthPasswordEncrypted = oauthPasswordEncrypted;
        this.oauthScope = oauthScope;
        this.pageSize = pageSize;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.updatedAt = updatedAt;
    }

    /** Atualiza os parâmetros de conexão e credenciais criptografadas do GLPI. */
    public void update(
            boolean enabled,
            GlpiApiVersion apiVersion,
            String baseUrl,
            String appTokenEncrypted,
            String userTokenEncrypted,
            String oauthClientId,
            String oauthClientSecretEncrypted,
            String oauthUsername,
            String oauthPasswordEncrypted,
            String oauthScope,
            int pageSize,
            int connectTimeoutMs,
            int readTimeoutMs,
            Instant updatedAt) {
        this.enabled = enabled;
        this.apiVersion = apiVersion == null ? GlpiApiVersion.V1 : apiVersion;
        this.baseUrl = baseUrl;
        this.appTokenEncrypted = appTokenEncrypted;
        this.userTokenEncrypted = userTokenEncrypted;
        this.oauthClientId = oauthClientId;
        this.oauthClientSecretEncrypted = oauthClientSecretEncrypted;
        this.oauthUsername = oauthUsername;
        this.oauthPasswordEncrypted = oauthPasswordEncrypted;
        this.oauthScope = oauthScope;
        this.pageSize = pageSize;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.updatedAt = updatedAt;
    }

    public Long getId() {
        return id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public GlpiApiVersion getApiVersion() {
        return apiVersion;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getAppTokenEncrypted() {
        return appTokenEncrypted;
    }

    public String getUserTokenEncrypted() {
        return userTokenEncrypted;
    }

    public String getOauthClientId() {
        return oauthClientId;
    }

    public String getOauthClientSecretEncrypted() {
        return oauthClientSecretEncrypted;
    }

    public String getOauthUsername() {
        return oauthUsername;
    }

    public String getOauthPasswordEncrypted() {
        return oauthPasswordEncrypted;
    }

    public String getOauthScope() {
        return oauthScope;
    }

    public int getPageSize() {
        return pageSize;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}