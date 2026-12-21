package com.parkpulse.integration.dns;

import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.service.AdConnectorConfigService;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.InitialLdapContext;
import javax.naming.ldap.LdapContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Implementação JNDI de {@link AdDnsTimestampClient} que consulta o atributo {@code createTimeStamp}
 * do nó DNS na partição {@code CN=MicrosoftDNS,DC=DomainDnsZones,<domainDn>} do Active Directory.
 */
@Component
public class JndiAdDnsTimestampClient implements AdDnsTimestampClient {

    private static final Logger log = LoggerFactory.getLogger(JndiAdDnsTimestampClient.class);
    private static final DateTimeFormatter GENERALIZED_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final AdConnectorConfigService adConnectorConfigService;

    public JndiAdDnsTimestampClient(AdConnectorConfigService adConnectorConfigService) {
        this.adConnectorConfigService = adConnectorConfigService;
    }

    @Override
    public Optional<Instant> fetchCreateTimestamp(String hostname, String fqdn) {
        String shortHost = extractShortHostname(hostname, fqdn);
        if (shortHost == null) {
            return Optional.empty();
        }
        Optional<AdConnectionSettings> settingsOpt = adConnectorConfigService.resolveRuntimeSettings();
        if (settingsOpt.isEmpty()) {
            return Optional.empty();
        }
        AdConnectionSettings settings = settingsOpt.get();
        String domainDn = extractDomainDn(settings.baseDn());
        if (domainDn == null) {
            return Optional.empty();
        }
        String dnsBaseDn = "CN=MicrosoftDNS,DC=DomainDnsZones," + domainDn;
        String escapedHost = escapeLdapFilterValue(shortHost);
        String filter = "(&(objectClass=dnsNode)(|(name=" + escapedHost + ")(dc=" + escapedHost + ")))";

        LdapContext context = null;
        try {
            context = openContext(buildEnvironment(settings));
            SearchControls controls = new SearchControls();
            controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
            controls.setReturningAttributes(new String[] {"createTimeStamp"});
            controls.setCountLimit(1);
            NamingEnumeration<SearchResult> results = context.search(dnsBaseDn, filter, controls);
            while (results.hasMore()) {
                SearchResult result = results.next();
                Attributes attrs = result.getAttributes();
                if (attrs != null) {
                    Attribute attr = attrs.get("createTimeStamp");
                    if (attr != null && attr.get() != null) {
                        return parseGeneralizedTime(attr.get().toString());
                    }
                }
            }
            return Optional.empty();
        } catch (NamingException ex) {
            log.warn("Falha ao consultar createTimeStamp DNS no AD para {}: {}", shortHost, ex.getMessage());
            return Optional.empty();
        } finally {
            closeQuietly(context);
        }
    }

    LdapContext openContext(Hashtable<String, Object> env) throws NamingException {
        return new InitialLdapContext(env, null);
    }

    private Hashtable<String, Object> buildEnvironment(AdConnectionSettings settings) {
        Hashtable<String, Object> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        env.put(Context.PROVIDER_URL, settings.ldapUrl());
        env.put(Context.SECURITY_AUTHENTICATION, "simple");
        env.put(Context.SECURITY_PRINCIPAL, settings.bindDn());
        env.put(Context.SECURITY_CREDENTIALS, settings.bindPassword() != null ? settings.bindPassword() : "");
        env.put("com.sun.jndi.ldap.connect.timeout", String.valueOf(settings.connectionTimeoutMs()));
        env.put("com.sun.jndi.ldap.read.timeout", String.valueOf(settings.readTimeoutMs()));
        return env;
    }

    static String extractDomainDn(String baseDn) {
        if (baseDn == null || baseDn.isBlank()) {
            return null;
        }
        List<String> dcParts = new ArrayList<>();
        for (String part : baseDn.split(",")) {
            String trimmed = part.trim();
            if (trimmed.toUpperCase(Locale.ROOT).startsWith("DC=")) {
                dcParts.add(trimmed);
            }
        }
        return dcParts.isEmpty() ? null : String.join(",", dcParts);
    }

    static String extractShortHostname(String hostname, String fqdn) {
        String candidate = hostname != null && !hostname.isBlank() ? hostname.trim() : fqdn;
        if (candidate == null || candidate.isBlank()) {
            return null;
        }
        int dot = candidate.indexOf('.');
        String shortName = dot > 0 ? candidate.substring(0, dot) : candidate;
        return shortName.trim().isEmpty() ? null : shortName.trim();
    }

    static Optional<Instant> parseGeneralizedTime(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String trimmed = value.trim();
        if (trimmed.length() < 14) {
            return Optional.empty();
        }
        try {
            LocalDateTime dateTime = LocalDateTime.parse(trimmed.substring(0, 14), GENERALIZED_TIME_FORMAT);
            return Optional.of(dateTime.toInstant(ZoneOffset.UTC));
        } catch (DateTimeParseException ex) {
            return Optional.empty();
        }
    }

    static String escapeLdapFilterValue(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> escaped.append("\\5c");
                case '*' -> escaped.append("\\2a");
                case '(' -> escaped.append("\\28");
                case ')' -> escaped.append("\\29");
                case '\0' -> escaped.append("\\00");
                default -> escaped.append(c);
            }
        }
        return escaped.toString();
    }

    private static void closeQuietly(LdapContext context) {
        if (context != null) {
            try {
                context.close();
            } catch (NamingException ignored) {
                // Ignorado no fechamento do contexto LDAP.
            }
        }
    }
}
