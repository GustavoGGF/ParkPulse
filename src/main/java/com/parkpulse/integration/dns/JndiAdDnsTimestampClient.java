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
import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.PartialResultException;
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
 * Implementação JNDI de {@link AdDnsTimestampClient} que consulta o timestamp do nó DNS nas partições
 * integradas do Active Directory ({@code DomainDnsZones}, {@code ForestDnsZones} e {@code CN=System}).
 * Prioriza o campo dinâmico {@code dwTimeStamp} do atributo binário {@code dnsRecord} (MS-DNSP),
 * com fallback para {@code whenChanged}, {@code createTimeStamp} e {@code whenCreated}.
 */
@Component
public class JndiAdDnsTimestampClient implements AdDnsTimestampClient {

    private static final Logger log = LoggerFactory.getLogger(JndiAdDnsTimestampClient.class);
    private static final DateTimeFormatter GENERALIZED_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Instant DNS_EPOCH = Instant.parse("1601-01-01T00:00:00Z");
    private static final int DNS_RECORD_MIN_LENGTH = 24;
    private static final int DNS_RECORD_TYPE_A = 1;
    private static final String[] RETURNING_ATTRIBUTES = {
        "dnsRecord",
        "whenChanged",
        "createTimeStamp",
        "whenCreated"
    };
    private static final String[] FALLBACK_TIME_ATTRIBUTES = {
        "whenChanged",
        "createTimeStamp",
        "whenCreated"
    };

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
        String zone = extractZoneFromFqdn(fqdn);
        List<String> searchBases = buildSearchBases(domainDn, zone);
        String escapedHost = escapeLdapFilterValue(shortHost);
        String filter = "(&(objectClass=dnsNode)(!(dNSTombstoned=TRUE))(|(name="
                + escapedHost + ")(dc=" + escapedHost + ")))";

        LdapContext context = null;
        try {
            context = openContext(buildEnvironment(settings));
            SearchControls controls = new SearchControls();
            controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
            controls.setReturningAttributes(RETURNING_ATTRIBUTES);
            controls.setCountLimit(1);

            for (String baseDn : searchBases) {
                Optional<Instant> found = searchTimestampInBase(context, baseDn, filter, controls, shortHost);
                if (found.isPresent()) {
                    return found;
                }
            }
            return Optional.empty();
        } catch (NamingException ex) {
            log.warn("Falha ao abrir contexto LDAP no AD para consultar timestamp DNS de {}: {}",
                    shortHost, ex.getMessage());
            return Optional.empty();
        } finally {
            closeQuietly(context);
        }
    }

    private Optional<Instant> searchTimestampInBase(
            LdapContext context,
            String baseDn,
            String filter,
            SearchControls controls,
            String shortHost) {
        try {
            NamingEnumeration<SearchResult> results = context.search(baseDn, filter, controls);
            while (results.hasMore()) {
                SearchResult result = results.next();
                Attributes attrs = result.getAttributes();
                if (attrs != null) {
                    Optional<Instant> ts = extractTimestamp(attrs);
                    if (ts.isPresent()) {
                        return ts;
                    }
                }
            }
        } catch (NameNotFoundException ex) {
            log.debug("Partição DNS {} não encontrada para {}: {}", baseDn, shortHost, ex.getMessage());
        } catch (PartialResultException ex) {
            log.debug("Resultado parcial ao consultar partição DNS {} para {}: {}",
                    baseDn, shortHost, ex.getMessage());
        } catch (NamingException ex) {
            log.warn("Falha ao consultar timestamp DNS em {} para {}: {}",
                    baseDn, shortHost, ex.getMessage());
        }
        return Optional.empty();
    }

    LdapContext openContext(Hashtable<String, Object> env) throws NamingException {
        return new InitialLdapContext(env, null);
    }

    Hashtable<String, Object> buildEnvironment(AdConnectionSettings settings) {
        Hashtable<String, Object> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        env.put(Context.PROVIDER_URL, settings.ldapUrl());
        env.put(Context.SECURITY_AUTHENTICATION, "simple");
        env.put(Context.SECURITY_PRINCIPAL, settings.bindDn());
        env.put(Context.SECURITY_CREDENTIALS, settings.bindPassword() != null ? settings.bindPassword() : "");
        env.put(Context.REFERRAL, "ignore");
        env.put("java.naming.ldap.attributes.binary", "dnsRecord");
        env.put("com.sun.jndi.ldap.connect.timeout", String.valueOf(settings.connectionTimeoutMs()));
        env.put("com.sun.jndi.ldap.read.timeout", String.valueOf(settings.readTimeoutMs()));
        return env;
    }

    static List<String> buildSearchBases(String domainDn, String zone) {
        List<String> partitions = List.of(
                "CN=MicrosoftDNS,DC=DomainDnsZones," + domainDn,
                "CN=MicrosoftDNS,DC=ForestDnsZones," + domainDn,
                "CN=MicrosoftDNS,CN=System," + domainDn);
        List<String> bases = new ArrayList<>();
        for (String partition : partitions) {
            if (zone != null) {
                bases.add("DC=" + zone + "," + partition);
            }
            bases.add(partition);
        }
        return bases;
    }

    static Optional<Instant> extractTimestamp(Attributes attrs) throws NamingException {
        Optional<Instant> dynamic = extractDnsRecordTimestamp(attrs.get("dnsRecord"));
        if (dynamic.isPresent()) {
            return dynamic;
        }
        for (String attrName : FALLBACK_TIME_ATTRIBUTES) {
            Attribute attr = attrs.get(attrName);
            if (attr != null && attr.get() != null) {
                Optional<Instant> parsed = parseGeneralizedTime(attr.get().toString());
                if (parsed.isPresent()) {
                    return parsed;
                }
            }
        }
        return Optional.empty();
    }

    static Optional<Instant> extractDnsRecordTimestamp(Attribute dnsRecordAttr) throws NamingException {
        if (dnsRecordAttr == null) {
            return Optional.empty();
        }
        Instant latestARecord = null;
        Instant latestAnyRecord = null;
        NamingEnumeration<?> values = dnsRecordAttr.getAll();
        while (values.hasMore()) {
            Object value = values.next();
            if (!(value instanceof byte[] raw) || raw.length < DNS_RECORD_MIN_LENGTH) {
                continue;
            }
            int wType = (raw[2] & 0xFF) | ((raw[3] & 0xFF) << 8);
            long dwTimeStamp = (raw[12] & 0xFFL)
                    | ((raw[13] & 0xFFL) << 8)
                    | ((raw[14] & 0xFFL) << 16)
                    | ((raw[15] & 0xFFL) << 24);
            if (dwTimeStamp <= 0) {
                continue;
            }
            Instant candidate = DNS_EPOCH.plusSeconds(dwTimeStamp * 3600L);
            if (wType == DNS_RECORD_TYPE_A) {
                if (latestARecord == null || candidate.isAfter(latestARecord)) {
                    latestARecord = candidate;
                }
            }
            if (latestAnyRecord == null || candidate.isAfter(latestAnyRecord)) {
                latestAnyRecord = candidate;
            }
        }
        return Optional.ofNullable(latestARecord != null ? latestARecord : latestAnyRecord);
    }

    static String extractZoneFromFqdn(String fqdn) {
        if (fqdn == null || fqdn.isBlank()) {
            return null;
        }
        String trimmed = fqdn.trim();
        int dot = trimmed.indexOf('.');
        if (dot <= 0 || dot >= trimmed.length() - 1) {
            return null;
        }
        String zone = trimmed.substring(dot + 1).trim();
        return zone.isEmpty() ? null : zone;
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
