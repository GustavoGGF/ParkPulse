package com.parkpulse.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Formulário de configuração do conector DNS na interface administrativa.
 */
public class DnsConnectorForm {

    private boolean enabled;

    @NotBlank(message = "Informe o endereço IP ou hostname do servidor DNS.")
    @Pattern(
            regexp = "^[a-zA-Z0-9.-]+$|^\\[[0-9a-fA-F:]+\\]$",
            message = "Informe um endereço IP ou hostname válido.")
    private String server = "";

    @Min(value = 1, message = "Porta DNS deve ser entre 1 e 65535.")
    @Max(value = 65535, message = "Porta DNS deve ser entre 1 e 65535.")
    private int port = 53;

    private String defaultZone = "";

    private String reverseSubnets = "";

    @Min(value = 500, message = "Timeout mínimo é 500 ms.")
    @Max(value = 30000, message = "Timeout máximo é 30000 ms.")
    private int timeoutMs = 3000;

    private boolean winrmEnabled = true;

    @Min(value = 1, message = "Porta WinRM deve ser entre 1 e 65535.")
    @Max(value = 65535, message = "Porta WinRM deve ser entre 1 e 65535.")
    private int winrmPort = 5986;

    private boolean winrmUseHttps = true;

    private String winrmUsername = "";

    private String winrmPassword = "";

    private boolean winrmTrustAllCerts = true;

    private boolean hasSavedWinrmPassword;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getServer() {
        return server;
    }

    public void setServer(String server) {
        this.server = server;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public String getDefaultZone() {
        return defaultZone;
    }

    public void setDefaultZone(String defaultZone) {
        this.defaultZone = defaultZone;
    }

    public String getReverseSubnets() {
        return reverseSubnets;
    }

    public void setReverseSubnets(String reverseSubnets) {
        this.reverseSubnets = reverseSubnets;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public boolean isWinrmEnabled() {
        return winrmEnabled;
    }

    public void setWinrmEnabled(boolean winrmEnabled) {
        this.winrmEnabled = winrmEnabled;
    }

    public int getWinrmPort() {
        return winrmPort;
    }

    public void setWinrmPort(int winrmPort) {
        this.winrmPort = winrmPort;
    }

    public boolean isWinrmUseHttps() {
        return winrmUseHttps;
    }

    public void setWinrmUseHttps(boolean winrmUseHttps) {
        this.winrmUseHttps = winrmUseHttps;
    }

    public String getWinrmUsername() {
        return winrmUsername;
    }

    public void setWinrmUsername(String winrmUsername) {
        this.winrmUsername = winrmUsername;
    }

    public String getWinrmPassword() {
        return winrmPassword;
    }

    public void setWinrmPassword(String winrmPassword) {
        this.winrmPassword = winrmPassword;
    }

    public boolean isWinrmTrustAllCerts() {
        return winrmTrustAllCerts;
    }

    public void setWinrmTrustAllCerts(boolean winrmTrustAllCerts) {
        this.winrmTrustAllCerts = winrmTrustAllCerts;
    }

    public boolean isHasSavedWinrmPassword() {
        return hasSavedWinrmPassword;
    }

    public void setHasSavedWinrmPassword(boolean hasSavedWinrmPassword) {
        this.hasSavedWinrmPassword = hasSavedWinrmPassword;
    }
}
