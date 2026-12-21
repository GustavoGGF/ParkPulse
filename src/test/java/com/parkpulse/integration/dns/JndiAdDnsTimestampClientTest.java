package com.parkpulse.integration.dns;

import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.service.AdConnectorConfigService;
import java.time.Instant;
import java.util.Hashtable;
import java.util.Optional;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.LdapContext;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JndiAdDnsTimestampClientTest {

    @Test
    void returnsEmptyWhenAdIsDisabled() {
        AdConnectorConfigService configService = mock(AdConnectorConfigService.class);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.empty());
        JndiAdDnsTimestampClient client = new JndiAdDnsTimestampClient(configService);

        assertThat(client.fetchCreateTimestamp("PC-01", "pc-01.corp.local")).isEmpty();
    }

    @Test
    void fetchesAndParsesCreateTimeStampFromDomainDnsZones() throws Exception {
        AdConnectorConfigService configService = mock(AdConnectorConfigService.class);
        AdConnectionSettings settings = new AdConnectionSettings(
                "ldap://ad.corp.local:389",
                "OU=Computers,DC=nt-lupatech,DC=com,DC=br",
                "CN=svc,DC=nt-lupatech,DC=com,DC=br",
                "secret",
                "(objectClass=computer)",
                3000,
                3000,
                500);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(settings));

        LdapContext ctx = mock(LdapContext.class);
        @SuppressWarnings("unchecked")
        NamingEnumeration<SearchResult> results = mock(NamingEnumeration.class);
        BasicAttributes attrs = new BasicAttributes();
        attrs.put(new BasicAttribute("createTimeStamp", "20261208135100.0Z"));
        SearchResult sr = new SearchResult("DC=LP00-DCONT01", null, attrs);

        when(results.hasMore()).thenReturn(true, false);
        when(results.next()).thenReturn(sr);
        when(ctx.search(
                eq("CN=MicrosoftDNS,DC=DomainDnsZones,DC=nt-lupatech,DC=com,DC=br"),
                eq("(&(objectClass=dnsNode)(|(name=LP00-DCONT01)(dc=LP00-DCONT01)))"),
                any(SearchControls.class)))
                .thenReturn(results);

        JndiAdDnsTimestampClient client = new JndiAdDnsTimestampClient(configService) {
            @Override
            LdapContext openContext(Hashtable<String, Object> env) {
                return ctx;
            }
        };

        Optional<Instant> timestamp = client.fetchCreateTimestamp("LP00-DCONT01", "LP00-DCONT01.nt-lupatech.com.br");
        assertThat(timestamp).contains(Instant.parse("2026-12-08T13:51:00Z"));
    }

    @Test
    void returnsEmptyOnNamingException() {
        AdConnectorConfigService configService = mock(AdConnectorConfigService.class);
        AdConnectionSettings settings = new AdConnectionSettings(
                "ldap://ad.corp.local:389",
                "DC=corp,DC=local",
                "CN=svc,DC=corp,DC=local",
                "secret",
                "(objectClass=computer)",
                3000,
                3000,
                500);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(settings));

        JndiAdDnsTimestampClient client = new JndiAdDnsTimestampClient(configService) {
            @Override
            LdapContext openContext(Hashtable<String, Object> env) throws NamingException {
                throw new NamingException("LDAP down");
            }
        };

        assertThat(client.fetchCreateTimestamp("PC-01", null)).isEmpty();
    }

    @Test
    void helperMethodsHandleEdgeCases() {
        assertThat(JndiAdDnsTimestampClient.extractDomainDn("OU=PCs,DC=nt-lupatech,DC=com,DC=br"))
                .isEqualTo("DC=nt-lupatech,DC=com,DC=br");
        assertThat(JndiAdDnsTimestampClient.extractDomainDn("OU=PCs")).isNull();
        assertThat(JndiAdDnsTimestampClient.extractDomainDn(null)).isNull();

        assertThat(JndiAdDnsTimestampClient.extractShortHostname("LP00-DCONT01.corp.local", null))
                .isEqualTo("LP00-DCONT01");
        assertThat(JndiAdDnsTimestampClient.extractShortHostname(null, "host01.corp.local"))
                .isEqualTo("host01");
        assertThat(JndiAdDnsTimestampClient.extractShortHostname(" ", " ")).isNull();

        assertThat(JndiAdDnsTimestampClient.parseGeneralizedTime("20261208135100.0Z"))
                .contains(Instant.parse("2026-12-08T13:51:00Z"));
        assertThat(JndiAdDnsTimestampClient.parseGeneralizedTime("invalid")).isEmpty();
        assertThat(JndiAdDnsTimestampClient.parseGeneralizedTime("2026")).isEmpty();
        assertThat(JndiAdDnsTimestampClient.parseGeneralizedTime(null)).isEmpty();

        assertThat(JndiAdDnsTimestampClient.escapeLdapFilterValue("a*b(c)d\\e\0"))
                .isEqualTo("a\\2ab\\28c\\29d\\5ce\\00");
    }
}
