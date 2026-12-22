package com.parkpulse.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Configuração persistida do conector DNS gerenciada pela interface administrativa.
 */
@Entity
@Table(name = "dns_connector_config")
public class DnsConnectorConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "server", nullable = false, length = 255)
    private String server;

    @Column(name = "port", nullable = false)
    private int port = 53;

    @Column(name = "default_zone", length = 255)
    private String defaultZone;

    @Column(name = "reverse_subnets")
    private String reverseSubnets;

    @Column(name = "timeout_ms", nullable = false)
    private int timeoutMs = 3000;

    @Column(name = "winrm_enabled", nullable = false)
    private boolean winrmEnabled = true;

    @Column(name = "winrm_port", nullable = false)
    private int winrmPort = 5986;

    @Column(name = "winrm_use_https", nullable = false)
    private boolean winrmUseHttps = true;

    @Column(name = "winrm_username", length = 255)
    private String winrmUsername;

    @Column(name = "winrm_password", length = 255)
    private String winrmPassword;

    @Column(name = "winrm_trust_all_certs", nullable = false)
    private boolean winrmTrustAllCerts = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DnsConnectorConfig() {
    }

    public DnsConnectorConfig(
            boolean enabled,
            String server,
            int port,
            String defaultZone,
            String reverseSubnets,
            int timeoutMs,
            Instant updatedAt) {
        this(enabled, server, port, defaultZone, reverseSubnets, timeoutMs,
                true, 5986, true, null, null, true, updatedAt);
    }

    public DnsConnectorConfig(
            boolean enabled,
            String server,
            int port,
            String defaultZone,
            String reverseSubnets,
            int timeoutMs,
            boolean winrmEnabled,
            int winrmPort,
            boolean winrmUseHttps,
            String winrmUsername,
            String winrmPassword,
            boolean winrmTrustAllCerts,
            Instant updatedAt) {
        this.enabled = enabled;
        this.server = server;
        this.port = port;
        this.defaultZone = defaultZone;
        this.reverseSubnets = reverseSubnets;
        this.timeoutMs = timeoutMs;
        this.winrmEnabled = winrmEnabled;
        this.winrmPort = winrmPort;
        this.winrmUseHttps = winrmUseHttps;
        this.winrmUsername = winrmUsername;
        this.winrmPassword = winrmPassword;
        this.winrmTrustAllCerts = winrmTrustAllCerts;
        this.updatedAt = updatedAt;
    }

    /** Atualiza os parâmetros de conexão, zonas e WinRM do conector DNS. */
    public void update(
            boolean enabled,
            String server,
            int port,
            String defaultZone,
            String reverseSubnets,
            int timeoutMs,
            boolean winrmEnabled,
            int winrmPort,
            boolean winrmUseHttps,
            String winrmUsername,
            String winrmPassword,
            boolean winrmTrustAllCerts,
            Instant updatedAt) {
        this.enabled = enabled;
        this.server = server;
        this.port = port;
        this.defaultZone = defaultZone;
        this.reverseSubnets = reverseSubnets;
        this.timeoutMs = timeoutMs;
        this.winrmEnabled = winrmEnabled;
        this.winrmPort = winrmPort;
        this.winrmUseHttps = winrmUseHttps;
        this.winrmUsername = winrmUsername;
        this.winrmPassword = winrmPassword;
        this.winrmTrustAllCerts = winrmTrustAllCerts;
        this.updatedAt = updatedAt;
    }

    public Long getId() {
        return id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getServer() {
        return server;
    }

    public int getPort() {
        return port;
    }

    public String getDefaultZone() {
        return defaultZone;
    }

    public String getReverseSubnets() {
        return reverseSubnets;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public boolean isWinrmEnabled() {
        return winrmEnabled;
    }

    public int getWinrmPort() {
        return winrmPort;
    }

    public boolean isWinrmUseHttps() {
        return winrmUseHttps;
    }

    public String getWinrmUsername() {
        return winrmUsername;
    }

    public String getWinrmPassword() {
        return winrmPassword;
    }

    public boolean isWinrmTrustAllCerts() {
        return winrmTrustAllCerts;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
