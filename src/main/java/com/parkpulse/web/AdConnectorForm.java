package com.parkpulse.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * DTO de formulário para configuração do conector Active Directory (LDAP) na interface web.
 */
public class AdConnectorForm {

    private boolean enabled;

    @NotBlank(message = "Informe a URL LDAP/LDAPS.")
    private String ldapUrl = "";

    @NotBlank(message = "Informe o Base DN.")
    private String baseDn = "";

    @NotBlank(message = "Informe o Bind DN.")
    private String bindDn = "";

    private String bindPassword = "";

    @NotBlank(message = "Informe o filtro de busca LDAP.")
    private String searchFilter = "(objectClass=computer)";

    @Min(value = 500, message = "Timeout de conexão mínimo: 500 ms.")
    @Max(value = 60000, message = "Timeout de conexão máximo: 60000 ms.")
    private int connectionTimeoutMs = 5000;

    @Min(value = 500, message = "Timeout de leitura mínimo: 500 ms.")
    @Max(value = 120000, message = "Timeout de leitura máximo: 120000 ms.")
    private int readTimeoutMs = 15000;

    @Min(value = 10, message = "Tamanho de página mínimo: 10.")
    @Max(value = 5000, message = "Tamanho de página máximo: 5000.")
    private int pageSize = 500;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getLdapUrl() {
        return ldapUrl;
    }

    public void setLdapUrl(String ldapUrl) {
        this.ldapUrl = ldapUrl;
    }

    public String getBaseDn() {
        return baseDn;
    }

    public void setBaseDn(String baseDn) {
        this.baseDn = baseDn;
    }

    public String getBindDn() {
        return bindDn;
    }

    public void setBindDn(String bindDn) {
        this.bindDn = bindDn;
    }

    public String getBindPassword() {
        return bindPassword;
    }

    public void setBindPassword(String bindPassword) {
        this.bindPassword = bindPassword;
    }

    public String getSearchFilter() {
        return searchFilter;
    }

    public void setSearchFilter(String searchFilter) {
        this.searchFilter = searchFilter;
    }

    public int getConnectionTimeoutMs() {
        return connectionTimeoutMs;
    }

    public void setConnectionTimeoutMs(int connectionTimeoutMs) {
        this.connectionTimeoutMs = connectionTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }
}
