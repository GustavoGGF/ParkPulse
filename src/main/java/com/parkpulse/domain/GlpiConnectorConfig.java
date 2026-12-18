package com.parkpulse.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

    @Column(name = "base_url", nullable = false, length = 512)
    private String baseUrl;

    @Column(name = "app_token_encrypted")
    private String appTokenEncrypted;

    @Column(name = "user_token_encrypted")
    private String userTokenEncrypted;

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
            String baseUrl,
            String appTokenEncrypted,
            String userTokenEncrypted,
            int pageSize,
            int connectTimeoutMs,
            int readTimeoutMs,
            Instant updatedAt) {
        this.enabled = enabled;
        this.baseUrl = baseUrl;
        this.appTokenEncrypted = appTokenEncrypted;
        this.userTokenEncrypted = userTokenEncrypted;
        this.pageSize = pageSize;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.updatedAt = updatedAt;
    }

    /** Atualiza os parâmetros de conexão e tokens criptografados do GLPI. */
    public void update(
            boolean enabled,
            String baseUrl,
            String appTokenEncrypted,
            String userTokenEncrypted,
            int pageSize,
            int connectTimeoutMs,
            int readTimeoutMs,
            Instant updatedAt) {
        this.enabled = enabled;
        this.baseUrl = baseUrl;
        this.appTokenEncrypted = appTokenEncrypted;
        this.userTokenEncrypted = userTokenEncrypted;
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

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getAppTokenEncrypted() {
        return appTokenEncrypted;
    }

    public String getUserTokenEncrypted() {
        return userTokenEncrypted;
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