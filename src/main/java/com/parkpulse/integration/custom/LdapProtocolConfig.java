package com.parkpulse.integration.custom;

/** Configurações específicas do protocolo LDAP genérico. */
public record LdapProtocolConfig(
        String ldapUrl,
        String baseDn,
        String searchFilter,
        String searchScope,
        int pageSize) {

    public LdapProtocolConfig {
        searchFilter = (searchFilter == null || searchFilter.isBlank()) ? "(objectClass=*)" : searchFilter.trim();
        searchScope = (searchScope == null || searchScope.isBlank()) ? "SUBTREE" : searchScope.trim().toUpperCase();
        pageSize = pageSize <= 0 ? 200 : Math.min(pageSize, 2000);
    }

    public static LdapProtocolConfig empty() {
        return new LdapProtocolConfig("", "", "(objectClass=computer)", "SUBTREE", 200);
    }
}
