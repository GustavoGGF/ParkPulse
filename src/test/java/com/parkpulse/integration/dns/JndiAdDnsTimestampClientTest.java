package com.parkpulse.integration.dns;

import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.service.AdConnectorConfigService;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Hashtable;
import java.util.Optional;
import javax.naming.Context;
import javax.naming.NameNotFoundException;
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

    private static final Instant DNS_EPOCH = Instant.parse("1601-01-01T00:00:00Z");
    private static final String EXPECTED_FILTER =
            "(&(objectClass=dnsNode)(!(dNSTombstoned=TRUE))(|(name=LP00-DCONT01)(dc=LP00-DCONT01)))";

    @Test
    void returnsEmptyWhenAdIsDisabled() {
        AdConnectorConfigService configService = mock(AdConnectorConfigService.class);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.empty());
        JndiAdDnsTimestampClient client = new JndiAdDnsTimestampClient(configService);

        assertThat(client.fetchCreateTimestamp("PC-01", "pc-01.corp.local")).isEmpty();
    }

    @Test
    void buildEnvironmentDisablesReferralsAndMarksDnsRecordAsBinary() {
        AdConnectorConfigService configService = mock(AdConnectorConfigService.class);
        JndiAdDnsTimestampClient client = new JndiAdDnsTimestampClient(configService);
        AdConnectionSettings settings = sampleSettings();

        Hashtable<String, Object> env = client.buildEnvironment(settings);

        assertThat(env.get(Context.REFERRAL)).isEqualTo("ignore");
        assertThat(env.get("java.naming.ldap.attributes.binary")).isEqualTo("dnsRecord");
    }

    @Test
    void fetchesAndParsesDynamicDnsRecordTimestampPreferringARecord() throws Exception {
        AdConnectorConfigService configService = mock(AdConnectorConfigService.class);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(sampleSettings()));

        Instant aRecordTime = Instant.parse("2026-12-10T15:00:00Z");
        Instant otherRecordTime = Instant.parse("2026-12-20T18:00:00Z");
        BasicAttribute dnsRecord = new BasicAttribute("dnsRecord");
        dnsRecord.add(buildDnsRecord(28, otherRecordTime));
        dnsRecord.add(buildDnsRecord(1, aRecordTime));

        BasicAttributes attrs = new BasicAttributes();
        attrs.put(dnsRecord);
        attrs.put(new BasicAttribute("whenChanged", "20261208135100.0Z"));

        LdapContext ctx = mock(LdapContext.class);
        @SuppressWarnings("unchecked")
        NamingEnumeration<SearchResult> results = mock(NamingEnumeration.class);
        when(results.hasMore()).thenReturn(true, false);
        when(results.next()).thenReturn(new SearchResult("DC=LP00-DCONT01", null, attrs));
        when(ctx.search(
                eq("DC=nt-lupatech.com.br,CN=MicrosoftDNS,DC=DomainDnsZones,DC=nt-lupatech,DC=com,DC=br"),
                eq(EXPECTED_FILTER),
                any(SearchControls.class)))
                .thenReturn(results);

        JndiAdDnsTimestampClient client = clientWithContext(configService, ctx);

        Optional<Instant> timestamp = client.fetchCreateTimestamp("LP00-DCONT01", "LP00-DCONT01.nt-lupatech.com.br");
        assertThat(timestamp).contains(aRecordTime);
    }

    @Test
    void fallsBackToWhenChangedCreateTimeStampAndWhenCreatedForStaticDnsRecord() throws Exception {
        BasicAttributes withWhenChanged = new BasicAttributes();
        BasicAttribute staticRecord = new BasicAttribute("dnsRecord");
        staticRecord.add(buildDnsRecordWithHours(1, 0L));
        withWhenChanged.put(staticRecord);
        withWhenChanged.put(new BasicAttribute("whenChanged", "20261209100000.0Z"));
        withWhenChanged.put(new BasicAttribute("createTimeStamp", "20261208135100.0Z"));
        assertThat(JndiAdDnsTimestampClient.extractTimestamp(withWhenChanged))
                .contains(Instant.parse("2026-12-09T10:00:00Z"));

        BasicAttributes withCreateTimeStamp = new BasicAttributes();
        withCreateTimeStamp.put(new BasicAttribute("createTimeStamp", "20261208135100.0Z"));
        withCreateTimeStamp.put(new BasicAttribute("whenCreated", "20261207120000.0Z"));
        assertThat(JndiAdDnsTimestampClient.extractTimestamp(withCreateTimeStamp))
                .contains(Instant.parse("2026-12-08T13:51:00Z"));

        BasicAttributes withWhenCreated = new BasicAttributes();
        withWhenCreated.put(new BasicAttribute("whenCreated", "20261207120000.0Z"));
        assertThat(JndiAdDnsTimestampClient.extractTimestamp(withWhenCreated))
                .contains(Instant.parse("2026-12-07T12:00:00Z"));
    }

    @Test
    void fallsBackToForestDnsZonesWhenDomainDnsZonesIsNotFound() throws Exception {
        AdConnectorConfigService configService = mock(AdConnectorConfigService.class);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(sampleSettings()));

        LdapContext ctx = mock(LdapContext.class);
        @SuppressWarnings("unchecked")
        NamingEnumeration<SearchResult> results = mock(NamingEnumeration.class);
        BasicAttributes attrs = new BasicAttributes();
        attrs.put(new BasicAttribute("createTimeStamp", "20261208135100.0Z"));

        when(ctx.search(
                eq("DC=nt-lupatech.com.br,CN=MicrosoftDNS,DC=DomainDnsZones,DC=nt-lupatech,DC=com,DC=br"),
                eq(EXPECTED_FILTER),
                any(SearchControls.class)))
                .thenThrow(new NameNotFoundException("Zone not found"));
        when(ctx.search(
                eq("CN=MicrosoftDNS,DC=DomainDnsZones,DC=nt-lupatech,DC=com,DC=br"),
                eq(EXPECTED_FILTER),
                any(SearchControls.class)))
                .thenThrow(new NameNotFoundException("Partition not found"));
        when(results.hasMore()).thenReturn(true, false);
        when(results.next()).thenReturn(new SearchResult("DC=LP00-DCONT01", null, attrs));
        when(ctx.search(
                eq("DC=nt-lupatech.com.br,CN=MicrosoftDNS,DC=ForestDnsZones,DC=nt-lupatech,DC=com,DC=br"),
                eq(EXPECTED_FILTER),
                any(SearchControls.class)))
                .thenReturn(results);

        JndiAdDnsTimestampClient client = clientWithContext(configService, ctx);

        Optional<Instant> timestamp = client.fetchCreateTimestamp("LP00-DCONT01", "LP00-DCONT01.nt-lupatech.com.br");
        assertThat(timestamp).contains(Instant.parse("2026-12-08T13:51:00Z"));
    }

    @Test
    void returnsEmptyOnNamingException() {
        AdConnectorConfigService configService = mock(AdConnectorConfigService.class);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(sampleSettings()));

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

        assertThat(JndiAdDnsTimestampClient.extractZoneFromFqdn("LP00-DCONT01.nt-lupatech.com.br"))
                .isEqualTo("nt-lupatech.com.br");
        assertThat(JndiAdDnsTimestampClient.extractZoneFromFqdn("LP00-DCONT01")).isNull();
        assertThat(JndiAdDnsTimestampClient.extractZoneFromFqdn(null)).isNull();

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

    private static AdConnectionSettings sampleSettings() {
        return new AdConnectionSettings(
                "ldap://ad.corp.local:389",
                "OU=Computers,DC=nt-lupatech,DC=com,DC=br",
                "CN=svc,DC=nt-lupatech,DC=com,DC=br",
                "secret",
                "(objectClass=computer)",
                3000,
                3000,
                500);
    }

    private static JndiAdDnsTimestampClient clientWithContext(
            AdConnectorConfigService configService, LdapContext ctx) {
        return new JndiAdDnsTimestampClient(configService) {
            @Override
            LdapContext openContext(Hashtable<String, Object> env) {
                return ctx;
            }
        };
    }

    private static byte[] buildDnsRecord(int wType, Instant timestamp) {
        long hours = ChronoUnit.HOURS.between(DNS_EPOCH, timestamp);
        return buildDnsRecordWithHours(wType, hours);
    }

    private static byte[] buildDnsRecordWithHours(int wType, long dwTimeStamp) {
        ByteBuffer buf = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN);
        buf.putShort((short) 4);
        buf.putShort((short) wType);
        buf.put((byte) 5);
        buf.put((byte) 0);
        buf.putShort((short) 0);
        buf.putInt(0);
        buf.putInt((int) dwTimeStamp);
        buf.putInt(3600);
        buf.putInt(0);
        buf.putInt(0x0A1B093B);
        return buf.array();
    }
}
