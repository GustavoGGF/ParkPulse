package com.parkpulse.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** Formulário MVC para configuração do conector MeshCentral na interface administrativa. */
public class MeshCentralConnectorForm {

    private boolean enabled;

    @NotBlank(message = "A URL WebSocket é obrigatória.")
    private String url;

    private String authToken;
    private boolean hasAuthToken;

    private String username;

    private String password;
    private boolean hasPassword;

    @Min(value = 500, message = "O timeout de conexão deve ser no mínimo 500 ms.")
    private int connectTimeoutMs = 5_000;

    @Min(value = 500, message = "O timeout de leitura deve ser no mínimo 500 ms.")
    private int readTimeoutMs = 15_000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getAuthToken() {
        return authToken;
    }

    public void setAuthToken(String authToken) {
        this.authToken = authToken;
    }

    public boolean isHasAuthToken() {
        return hasAuthToken;
    }

    public void setHasAuthToken(boolean hasAuthToken) {
        this.hasAuthToken = hasAuthToken;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public boolean isHasPassword() {
        return hasPassword;
    }

    public void setHasPassword(boolean hasPassword) {
        this.hasPassword = hasPassword;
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
