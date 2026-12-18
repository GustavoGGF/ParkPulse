package com.parkpulse.web;

import com.parkpulse.integration.glpi.GlpiApiVersion;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * Formulário de configuração do conector GLPI (REST API).
 */
public class GlpiConnectorForm {

    private boolean enabled;

    private GlpiApiVersion apiVersion = GlpiApiVersion.V1;

    @NotBlank(message = "Informe a URL base da REST API do GLPI.")
    private String baseUrl;

    private String appToken;

    private String userToken;

    private String oauthClientId;

    private String oauthClientSecret;

    private String oauthUsername;

    private String oauthPassword;

    private String oauthScope = "api";

    @Min(value = 1, message = "O tamanho da página deve ser maior que zero.")
    private int pageSize = 200;

    @Min(value = 100, message = "Timeout de conexão mínimo: 100 ms.")
    private int connectTimeoutMs = 5000;

    @Min(value = 100, message = "Timeout de leitura mínimo: 100 ms.")
    private int readTimeoutMs = 15000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public GlpiApiVersion getApiVersion() {
        return apiVersion;
    }

    public void setApiVersion(GlpiApiVersion apiVersion) {
        this.apiVersion = apiVersion == null ? GlpiApiVersion.V1 : apiVersion;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getAppToken() {
        return appToken;
    }

    public void setAppToken(String appToken) {
        this.appToken = appToken;
    }

    public String getUserToken() {
        return userToken;
    }

    public void setUserToken(String userToken) {
        this.userToken = userToken;
    }

    public String getOauthClientId() {
        return oauthClientId;
    }

    public void setOauthClientId(String oauthClientId) {
        this.oauthClientId = oauthClientId;
    }

    public String getOauthClientSecret() {
        return oauthClientSecret;
    }

    public void setOauthClientSecret(String oauthClientSecret) {
        this.oauthClientSecret = oauthClientSecret;
    }

    public String getOauthUsername() {
        return oauthUsername;
    }

    public void setOauthUsername(String oauthUsername) {
        this.oauthUsername = oauthUsername;
    }

    public String getOauthPassword() {
        return oauthPassword;
    }

    public void setOauthPassword(String oauthPassword) {
        this.oauthPassword = oauthPassword;
    }

    public String getOauthScope() {
        return oauthScope;
    }

    public void setOauthScope(String oauthScope) {
        this.oauthScope = oauthScope;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }
}