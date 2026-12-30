package com.parkpulse.integration.ad;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.Control;
import javax.naming.ldap.InitialLdapContext;
import javax.naming.ldap.LdapContext;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.PagedResultsControl;
import javax.naming.ldap.PagedResultsResponseControl;
import org.springframework.stereotype.Component;

/**
 * Implementação JNDI de {@link AdLdapClient} com suporte a {@code ldap://}, {@code ldaps://}
 * e paginação {@link PagedResultsControl} para diretórios Active Directory.
 */
@Component
public class JndiAdLdapClient implements AdLdapClient {

    private static final Pattern SAFE_FILTER_PATTERN =
            Pattern.compile("^[a-zA-Z0-9_=()*&|!.,\\-\\s]+$");
    private static final Pattern SAFE_HOST_PATTERN =
            Pattern.compile("^[a-zA-Z0-9.-]+$|^\\[[0-9a-fA-F:]+\\]$");

    private static final String[] COMPUTER_ATTRIBUTES = {
        "distinguishedName",
        "cn",
        "dNSHostName",
        "operatingSystem",
        "userAccountControl",
        "lastLogonTimestamp"
    };

    @Override
    public AdConnectionTestResult testConnection(AdConnectionSettings settings) {
        long startNanos = System.nanoTime();
        LdapContext context = null;
        try {
            LdapName baseDn = parseBaseDn(settings.baseDn());
            String searchFilter = validateSearchFilter(settings.searchFilter());
            context = openContext(buildEnvironment(settings));
            SearchControls controls = new SearchControls();
            controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
            controls.setReturningAttributes(new String[] {"cn"});
            NamingEnumeration<SearchResult> results =
                    context.search(baseDn, searchFilter, controls);
            int count = 0;
            while (results.hasMore()) {
                results.next();
                count++;
            }
            return AdConnectionTestResult.ok(count, elapsedMs(startNanos));
        } catch (NamingException | IllegalArgumentException ex) {
            return AdConnectionTestResult.failure(ex.getMessage(), elapsedMs(startNanos));
        } finally {
            closeQuietly(context);
        }
    }

    @Override
    public List<AdComputerEntry> fetchComputers(AdConnectionSettings settings) {
        LdapContext context = null;
        try {
            LdapName baseDn = parseBaseDn(settings.baseDn());
            String searchFilter = validateSearchFilter(settings.searchFilter());
            context = openContext(buildEnvironment(settings));
            SearchControls controls = new SearchControls();
            controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
            controls.setReturningAttributes(COMPUTER_ATTRIBUTES);

            List<AdComputerEntry> entries = new ArrayList<>();
            byte[] cookie = null;
            int pageSize = settings.pageSize() > 0 ? settings.pageSize() : 500;
            do {
                context.setRequestControls(new Control[] {
                    new PagedResultsControl(pageSize, cookie, Control.CRITICAL)
                });
                NamingEnumeration<SearchResult> results =
                        context.search(baseDn, searchFilter, controls);
                while (results.hasMore()) {
                    entries.add(toEntry(results.next()));
                }
                cookie = extractCookie(context.getResponseControls());
            } while (cookie != null && cookie.length > 0);
            return List.copyOf(entries);
        } catch (NamingException | IOException ex) {
            throw new IllegalStateException("Failed to fetch computers from Active Directory: " + ex.getMessage(), ex);
        } finally {
            closeQuietly(context);
        }
    }

    LdapContext openContext(Hashtable<String, Object> env) throws NamingException {
        return new InitialLdapContext(env, null);
    }

    /** Valida e normaliza URL, Base DN e filtro LDAP antes da execução de consultas JNDI. */
    public static AdConnectionSettings sanitizeSettings(AdConnectionSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("LDAP settings must not be null");
        }
        String validatedUrl = validateLdapUrl(settings.ldapUrl());
        LdapName validatedBaseDn;
        try {
            validatedBaseDn = parseBaseDn(settings.baseDn());
        } catch (NamingException ex) {
            throw new IllegalArgumentException("Invalid LDAP Base DN: " + ex.getMessage(), ex);
        }
        String validatedFilter = validateSearchFilter(settings.searchFilter());
        return new AdConnectionSettings(
                validatedUrl,
                validatedBaseDn.toString(),
                settings.bindDn(),
                settings.bindPassword(),
                validatedFilter,
                settings.connectionTimeoutMs(),
                settings.readTimeoutMs(),
                settings.pageSize());
    }

    static LdapName parseBaseDn(String rawBaseDn) throws NamingException {
        if (rawBaseDn == null || rawBaseDn.isBlank()) {
            throw new IllegalArgumentException("LDAP Base DN must not be blank");
        }
        String trimmed = rawBaseDn.trim();
        if (containsControlChar(trimmed)) {
            throw new IllegalArgumentException("LDAP Base DN must not contain control characters");
        }
        LdapName parsed = new LdapName(trimmed);
        if (parsed.getRdns().isEmpty()) {
            throw new IllegalArgumentException("LDAP Base DN must contain at least one RDN");
        }
        return new LdapName(new ArrayList<>(parsed.getRdns()));
    }

    static String validateSearchFilter(String rawFilter) {
        if (rawFilter == null || rawFilter.isBlank()) {
            throw new IllegalArgumentException("LDAP search filter must not be blank");
        }
        String filter = rawFilter.trim();
        if (filter.length() > 512) {
            throw new IllegalArgumentException("LDAP search filter exceeds maximum length");
        }
        if (containsControlChar(filter)) {
            throw new IllegalArgumentException("LDAP search filter must not contain control characters");
        }
        if (!filter.startsWith("(") || !filter.endsWith(")")) {
            throw new IllegalArgumentException("LDAP search filter must be enclosed in parentheses");
        }
        if (!SAFE_FILTER_PATTERN.matcher(filter).matches()) {
            throw new IllegalArgumentException("LDAP search filter contains disallowed characters");
        }
        int depth = 0;
        for (int i = 0; i < filter.length(); i++) {
            char ch = filter.charAt(i);
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth < 0) {
                    throw new IllegalArgumentException("LDAP search filter has unbalanced parentheses");
                }
                if (depth == 0 && i < filter.length() - 1) {
                    throw new IllegalArgumentException("LDAP search filter must be a single top-level expression");
                }
            }
        }
        if (depth != 0) {
            throw new IllegalArgumentException("LDAP search filter has unbalanced parentheses");
        }
        return filter;
    }

    private static boolean containsControlChar(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                return true;
            }
        }
        return false;
    }

    static String validateLdapUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("LDAP URL must not be blank");
        }
        URI uri = URI.create(rawUrl.trim());
        String scheme = uri.getScheme();
        if (!"ldap".equalsIgnoreCase(scheme) && !"ldaps".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("LDAP URL must use ldap:// or ldaps:// scheme");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("LDAP URL must include a valid host");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("LDAP URL must not contain user info");
        }
        if (uri.getFragment() != null) {
            throw new IllegalArgumentException("LDAP URL must not contain fragment");
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (!SAFE_HOST_PATTERN.matcher(normalizedHost).matches() || isDisallowedHost(normalizedHost)) {
            throw new IllegalArgumentException("LDAP URL host is not allowed: " + host);
        }
        return rawUrl.trim();
    }

    private static boolean isDisallowedHost(String host) {
        String unwrapped = host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1)
                : host;
        try {
            for (InetAddress address : InetAddress.getAllByName(unwrapped)) {
                if (address.isLinkLocalAddress()
                        || address.isAnyLocalAddress()
                        || address.isMulticastAddress()) {
                    return true;
                }
            }
        } catch (UnknownHostException ignored) {
            // Unresolvable internal/test hostnames already passed SAFE_HOST_PATTERN syntax validation.
        }
        return false;
    }

    private Hashtable<String, Object> buildEnvironment(AdConnectionSettings settings) {
        Hashtable<String, Object> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        env.put(Context.PROVIDER_URL, validateLdapUrl(settings.ldapUrl()));
        env.put(Context.SECURITY_AUTHENTICATION, "simple");
        env.put(Context.SECURITY_PRINCIPAL, settings.bindDn());
        env.put(Context.SECURITY_CREDENTIALS, settings.bindPassword() != null ? settings.bindPassword() : "");
        env.put("com.sun.jndi.ldap.connect.timeout", String.valueOf(settings.connectionTimeoutMs()));
        env.put("com.sun.jndi.ldap.read.timeout", String.valueOf(settings.readTimeoutMs()));
        return env;
    }

    private static AdComputerEntry toEntry(SearchResult result) throws NamingException {
        Attributes attrs = result.getAttributes();
        String dn = attrValue(attrs, "distinguishedName");
        if (dn == null) {
            dn = result.getNameInNamespace();
        }
        return new AdComputerEntry(
                dn,
                attrValue(attrs, "cn"),
                attrValue(attrs, "dNSHostName"),
                attrValue(attrs, "operatingSystem"),
                attrValue(attrs, "userAccountControl"),
                attrValue(attrs, "lastLogonTimestamp"));
    }

    private static String attrValue(Attributes attrs, String name) throws NamingException {
        if (attrs == null) {
            return null;
        }
        Attribute attr = attrs.get(name);
        if (attr == null || attr.get() == null) {
            return null;
        }
        return String.valueOf(attr.get());
    }

    private static byte[] extractCookie(Control[] responseControls) {
        if (responseControls == null) {
            return null;
        }
        for (Control control : responseControls) {
            if (control instanceof PagedResultsResponseControl paged) {
                return paged.getCookie();
            }
        }
        return null;
    }

    private static void closeQuietly(LdapContext context) {
        if (context != null) {
            try {
                context.close();
            } catch (NamingException ignored) {
                // Ignora erro ao fechar contexto LDAP
            }
        }
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
