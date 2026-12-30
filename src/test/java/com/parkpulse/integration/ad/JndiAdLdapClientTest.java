package com.parkpulse.integration.ad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Hashtable;
import java.util.List;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.Control;
import javax.naming.ldap.LdapContext;
import javax.naming.ldap.LdapName;
import org.junit.jupiter.api.Test;

class JndiAdLdapClientTest {

    private static final AdConnectionSettings SETTINGS = new AdConnectionSettings(
            "ldap://dc01.corp.local:389",
            "OU=Computers,DC=corp,DC=local",
            "CN=svc,DC=corp,DC=local",
            "secret",
            "(objectClass=computer)",
            5000,
            15000,
            500);

    @Test
    void testConnectionShouldReturnOkWithCount() throws Exception {
        LdapContext ctx = mock(LdapContext.class);
        @SuppressWarnings("unchecked")
        NamingEnumeration<SearchResult> enumeration = mock(NamingEnumeration.class);
        when(enumeration.hasMore()).thenReturn(true, true, false);
        when(enumeration.next()).thenReturn(new SearchResult("CN=PC1", null, new BasicAttributes()));
        when(ctx.search(eq(new LdapName(SETTINGS.baseDn())), eq(SETTINGS.searchFilter()), any(SearchControls.class)))
                .thenReturn(enumeration);

        JndiAdLdapClient client = new JndiAdLdapClient() {
            @Override
            LdapContext openContext(Hashtable<String, Object> env) {
                return ctx;
            }
        };

        AdConnectionTestResult result = client.testConnection(SETTINGS);

        assertThat(result.success()).isTrue();
        assertThat(result.sampleCount()).isEqualTo(2);
    }

    @Test
    void testConnectionShouldReturnFailureOnNamingException() {
        JndiAdLdapClient client = new JndiAdLdapClient() {
            @Override
            LdapContext openContext(Hashtable<String, Object> env) throws NamingException {
                throw new NamingException("Invalid credentials");
            }
        };

        AdConnectionTestResult result = client.testConnection(SETTINGS);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("Invalid credentials");
    }

    @Test
    void fetchComputersShouldExtractAttributesAndPropagateErrors() throws Exception {
        LdapContext ctx = mock(LdapContext.class);
        BasicAttributes attrs = new BasicAttributes();
        attrs.put("distinguishedName", "CN=PC-01,DC=corp,DC=local");
        attrs.put("cn", "PC-01");
        attrs.put("dNSHostName", "pc-01.corp.local");
        attrs.put("operatingSystem", "Windows 11");
        attrs.put("userAccountControl", "4096");
        attrs.put("lastLogonTimestamp", "134129520000000000");
        SearchResult sr = new SearchResult("CN=PC-01", null, attrs);

        @SuppressWarnings("unchecked")
        NamingEnumeration<SearchResult> enumeration = mock(NamingEnumeration.class);
        when(enumeration.hasMore()).thenReturn(true, false);
        when(enumeration.next()).thenReturn(sr);
        when(ctx.search(eq(new LdapName(SETTINGS.baseDn())), eq(SETTINGS.searchFilter()), any(SearchControls.class)))
                .thenReturn(enumeration);
        when(ctx.getResponseControls()).thenReturn(new Control[0]);

        JndiAdLdapClient client = new JndiAdLdapClient() {
            @Override
            LdapContext openContext(Hashtable<String, Object> env) {
                return ctx;
            }
        };

        List<AdComputerEntry> entries = client.fetchComputers(SETTINGS);
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().cn()).isEqualTo("PC-01");
        assertThat(entries.getFirst().dnsHostName()).isEqualTo("pc-01.corp.local");

        JndiAdLdapClient failingClient = new JndiAdLdapClient() {
            @Override
            LdapContext openContext(Hashtable<String, Object> env) throws NamingException {
                throw new NamingException("Connection refused");
            }
        };
        assertThatThrownBy(() -> failingClient.fetchComputers(SETTINGS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Connection refused");
    }

    @Test
    void parseBaseDnAndValidateSearchFilterShouldRejectInjectionAttempts() throws Exception {
        assertThat(JndiAdLdapClient.parseBaseDn(" OU=Computers,DC=corp,DC=local "))
                .isEqualTo(new LdapName("OU=Computers,DC=corp,DC=local"));
        assertThatThrownBy(() -> JndiAdLdapClient.parseBaseDn(" "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.parseBaseDn("not-a-valid-dn"))
                .isInstanceOf(NamingException.class);

        assertThat(JndiAdLdapClient.validateSearchFilter(" (objectClass=computer) "))
                .isEqualTo("(objectClass=computer)");
        assertThatThrownBy(() -> JndiAdLdapClient.validateSearchFilter(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.validateSearchFilter("objectClass=computer"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.validateSearchFilter("(objectClass=computer\0)"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.validateSearchFilter("(objectClass=computer))("))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.validateSearchFilter("((objectClass=computer)"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.validateSearchFilter("(objectClass=computer)(cn=*)"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("single top-level");
        assertThatThrownBy(() -> JndiAdLdapClient.validateSearchFilter("(cn=pc;drop)"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("disallowed");

        assertThat(JndiAdLdapClient.validateLdapUrl("ldaps://dc01.corp.local:636"))
                .isEqualTo("ldaps://dc01.corp.local:636");
        assertThatThrownBy(() -> JndiAdLdapClient.validateLdapUrl(" "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.validateLdapUrl("http://dc01.corp.local:80"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.validateLdapUrl("ldap://169.254.169.254:389"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> JndiAdLdapClient.validateLdapUrl("ldap://[fe80::1]:389"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> JndiAdLdapClient.validateLdapUrl("ldap://[::]:389"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> JndiAdLdapClient.validateLdapUrl("ldap://224.0.0.1:389"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> JndiAdLdapClient.validateLdapUrl("ldap://user:pass@dc01.corp.local:389"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("user info");
        assertThatThrownBy(() -> JndiAdLdapClient.validateLdapUrl("ldap://dc01.corp.local:389#frag"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("fragment");

        JndiAdLdapClient client = new JndiAdLdapClient();
        AdConnectionSettings invalidSettings = new AdConnectionSettings(
                "ldap://dc01.corp.local:389",
                "OU=Computers,DC=corp,DC=local",
                "CN=svc,DC=corp,DC=local",
                "secret",
                "invalid-filter",
                5000,
                15000,
                500);
        AdConnectionTestResult result = client.testConnection(invalidSettings);
        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("parentheses");

        assertThatThrownBy(() -> JndiAdLdapClient.parseBaseDn("OU=Computers\r\n,DC=corp,DC=local"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("control characters");
        assertThatThrownBy(() -> JndiAdLdapClient.validateSearchFilter("(" + "a".repeat(520) + ")"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maximum length");
        assertThatThrownBy(() -> JndiAdLdapClient.sanitizeSettings(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JndiAdLdapClient.sanitizeSettings(new AdConnectionSettings(
                "ldap://dc01.corp.local:389", "not-a-valid-dn", "CN=svc,DC=corp,DC=local",
                "secret", "(objectClass=computer)", 5000, 15000, 500)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Base DN");
        AdConnectionSettings sanitized = JndiAdLdapClient.sanitizeSettings(SETTINGS);
        assertThat(sanitized.baseDn()).isEqualTo(SETTINGS.baseDn());
        assertThat(sanitized.searchFilter()).isEqualTo(SETTINGS.searchFilter());
    }
}
