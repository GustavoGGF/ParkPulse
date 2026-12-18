package com.parkpulse.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * Formulário de configuração do conector GLPI (REST API).
 */
public class GlpiConnectorForm {

    private boolean enabled;

    @NotBlank(message = "Informe a URL base da REST API do GLPI (ex: https://glpi.empresa.com/apirest.php).")
    private String baseUrl;

    private String appToken;

    private String userToken;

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