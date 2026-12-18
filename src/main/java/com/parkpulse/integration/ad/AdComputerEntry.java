package com.parkpulse.integration.ad;

/**
 * Representa uma entrada de computador coletada do Active Directory via LDAP.
 */
public record AdComputerEntry(
        String distinguishedName,
        String cn,
        String dnsHostName,
        String operatingSystem,
        String userAccountControl,
        String lastLogonTimestamp) {
}
