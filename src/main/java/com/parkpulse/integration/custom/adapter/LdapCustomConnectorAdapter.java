package com.parkpulse.integration.custom.adapter;

import tools.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.CustomConnectorAdapter;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.LdapProtocolConfig;
import com.parkpulse.integration.custom.RawAssetRecord;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.Control;
import javax.naming.ldap.InitialLdapContext;
import javax.naming.ldap.LdapContext;
import javax.naming.ldap.PagedResultsControl;
import javax.naming.ldap.PagedResultsResponseControl;
import org.springframework.stereotype.Component;

/** Adapter genérico JNDI/LDAP suportando bind simples autenticado e paginação {@code PagedResultsControl}. */
@Component
public class LdapCustomConnectorAdapter implements CustomConnectorAdapter {

    private final ObjectMapper objectMapper;

    public LdapCustomConnectorAdapter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public CustomConnectorProtocol protocol() {
        return CustomConnectorProtocol.LDAP;
    }

    /** Consulta entradas no diretório LDAP/LDAPS e converte atributos em {@link RawAssetRecord}. */
    @Override
    public List<RawAssetRecord> fetchRecords(CustomConnectorDefinition definition, int maxItemsOverride) {
        LdapProtocolConfig config = definition.ldapConfig() != null ? definition.ldapConfig() : LdapProtocolConfig.empty();
        if (config.ldapUrl() == null || config.ldapUrl().isBlank()) {
            throw new IllegalArgumentException("LDAP URL must not be blank");
        }
        String url = config.ldapUrl().trim();
        if (!url.startsWith("ldap://") && !url.startsWith("ldaps://")) {
            throw new IllegalArgumentException("LDAP URL must start with ldap:// or ldaps://");
        }

        Hashtable<String, String> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        env.put(Context.PROVIDER_URL, url);
        env.put("com.sun.jndi.ldap.connect.timeout", String.valueOf(Math.max(500, definition.connectTimeoutMs())));
        env.put("com.sun.jndi.ldap.read.timeout", String.valueOf(Math.max(500, definition.readTimeoutMs())));
        if (definition.trustAllCerts() && url.startsWith("ldaps://")) {
            env.put("java.naming.ldap.factory.socket", TrustAllLdapSocketFactory.class.getName());
        }
        if (definition.authType() != CustomConnectorAuthType.SIMPLE_BIND
                && definition.authType() != CustomConnectorAuthType.BASIC) {
            throw new IllegalArgumentException("LDAP connector requires SIMPLE_BIND or BASIC authentication");
        }
        String bindDn = definition.authConfig().bindDn();
        if (bindDn == null || bindDn.isBlank()) {
            bindDn = definition.authConfig().username();
        }
        if (bindDn == null || bindDn.isBlank()) {
            throw new IllegalArgumentException("LDAP bind DN or username must not be blank");
        }
        env.put(Context.SECURITY_AUTHENTICATION, "simple");
        env.put(Context.SECURITY_PRINCIPAL, bindDn.trim());
        env.put(Context.SECURITY_CREDENTIALS, definition.secret("password"));

        SearchControls controls = new SearchControls();
        controls.setSearchScope("ONELEVEL".equalsIgnoreCase(config.searchScope())
                ? SearchControls.ONELEVEL_SCOPE
                : SearchControls.SUBTREE_SCOPE);
        if (maxItemsOverride > 0) {
            controls.setCountLimit(maxItemsOverride);
        }

        List<RawAssetRecord> records = new ArrayList<>();
        LdapContext ctx = null;
        try {
            ctx = new InitialLdapContext(env, null);
            int pageSize = maxItemsOverride > 0 ? Math.min(maxItemsOverride, config.pageSize()) : config.pageSize();
            byte[] cookie = null;
            do {
                try {
                    ctx.setRequestControls(new Control[]{new PagedResultsControl(pageSize, cookie, Control.NONCRITICAL)});
                } catch (IOException ignored) {
                    // Prossegue sem paginação se o servidor não suportar o controle.
                }
                NamingEnumeration<SearchResult> results =
                        ctx.search(config.baseDn() == null ? "" : config.baseDn().trim(), config.searchFilter(), controls);
                while (results.hasMore() && (maxItemsOverride <= 0 || records.size() < maxItemsOverride)) {
                    SearchResult result = results.next();
                    records.add(toRawRecord(result.getAttributes(), result.getNameInNamespace()));
                }
                if (maxItemsOverride > 0 && records.size() >= maxItemsOverride) {
                    break;
                }
                cookie = extractCookie(ctx.getResponseControls());
            } while (cookie != null && cookie.length > 0);
            return records;
        } catch (Exception ex) {
            throw new IllegalStateException("LDAP connector failed: " + ex.getMessage(), ex);
        } finally {
            if (ctx != null) {
                try {
                    ctx.close();
                } catch (Exception ignored) {
                    // Fechamento best-effort.
                }
            }
        }
    }

    private RawAssetRecord toRawRecord(Attributes attrs, String dn) throws Exception {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("dn", dn);
        if (attrs != null) {
            NamingEnumeration<? extends Attribute> all = attrs.getAll();
            while (all.hasMore()) {
                Attribute attr = all.next();
                Object value = attr.get();
                fields.put(attr.getID(), value != null ? value.toString() : null);
            }
        }
        return new RawAssetRecord(fields, objectMapper.writeValueAsString(fields));
    }

    private static byte[] extractCookie(Control[] responseControls) {
        if (responseControls == null) {
            return null;
        }
        for (Control control : responseControls) {
            if (control instanceof PagedResultsResponseControl prrc) {
                return prrc.getCookie();
            }
        }
        return null;
    }
}
