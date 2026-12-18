package com.parkpulse.integration.dns;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.xbill.DNS.ARecord;
import org.xbill.DNS.DClass;
import org.xbill.DNS.Lookup;
import org.xbill.DNS.Name;
import org.xbill.DNS.PTRRecord;
import org.xbill.DNS.Record;
import org.xbill.DNS.ReverseMap;
import org.xbill.DNS.SimpleResolver;
import org.xbill.DNS.TextParseException;
import org.xbill.DNS.Type;

/**
 * Implementação de {@link DnsLookupClient} utilizando {@code dnsjava} ({@code SimpleResolver} e {@code Lookup}).
 */
@Component
public class DnsJavaLookupClient implements DnsLookupClient {

    @Override
    public List<String> lookupA(String fqdn, DnsProperties settings) {
        if (fqdn == null || fqdn.isBlank()) {
            return List.of();
        }
        try {
            Lookup lookup = new Lookup(fqdn.trim(), Type.A);
            lookup.setResolver(buildResolver(settings));
            Record[] records = lookup.run();
            if (lookup.getResult() == Lookup.TRY_AGAIN) {
                throw new DnsLookupException("Timeout/TRY_AGAIN ao consultar registro A para " + fqdn + ": " + lookup.getErrorString());
            }
            if (records == null || lookup.getResult() != Lookup.SUCCESSFUL) {
                return List.of();
            }
            List<String> ips = new ArrayList<>();
            for (Record record : records) {
                if (record instanceof ARecord aRecord && aRecord.getAddress() != null) {
                    ips.add(aRecord.getAddress().getHostAddress());
                }
            }
            return List.copyOf(ips);
        } catch (TextParseException | UnknownHostException ex) {
            throw new DnsLookupException("Erro ao consultar registro A para " + fqdn + ": " + ex.getMessage(), ex);
        }
    }

    @Override
    public List<String> lookupPtr(String ip, DnsProperties settings) {
        if (ip == null || ip.isBlank()) {
            return List.of();
        }
        try {
            Name reverseName = ReverseMap.fromAddress(ip.trim());
            Lookup lookup = new Lookup(reverseName, Type.PTR);
            lookup.setResolver(buildResolver(settings));
            Record[] records = lookup.run();
            if (lookup.getResult() == Lookup.TRY_AGAIN) {
                throw new DnsLookupException("Timeout/TRY_AGAIN ao consultar registro PTR para " + ip + ": " + lookup.getErrorString());
            }
            if (records == null || lookup.getResult() != Lookup.SUCCESSFUL) {
                return List.of();
            }
            List<String> hostnames = new ArrayList<>();
            for (Record record : records) {
                if (record instanceof PTRRecord ptrRecord && ptrRecord.getTarget() != null) {
                    hostnames.add(stripTrailingDot(ptrRecord.getTarget().toString(true)));
                }
            }
            return List.copyOf(hostnames);
        } catch (UnknownHostException ex) {
            throw new DnsLookupException("Endereço IP inválido para consulta PTR: " + ip, ex);
        }
    }

    @Override
    public DnsConnectionTestResult testConnection(DnsProperties settings) {
        if (settings == null || !settings.isConfigured()) {
            return new DnsConnectionTestResult(false, "Informe o endereço do servidor DNS.");
        }
        try {
            SimpleResolver resolver = buildResolver(settings);
            String target = settings.normalizedDefaultZone() != null
                    ? settings.normalizedDefaultZone()
                    : "localhost.";
            Lookup lookup = new Lookup(target, Type.SOA, DClass.IN);
            lookup.setResolver(resolver);
            lookup.run();
            int result = lookup.getResult();
            if (result == Lookup.TRY_AGAIN || result == Lookup.UNRECOVERABLE) {
                return new DnsConnectionTestResult(false,
                        "Falha ao consultar servidor DNS " + settings.server() + ": " + lookup.getErrorString());
            }
            return new DnsConnectionTestResult(true,
                    "Conexão com servidor DNS " + settings.server() + ":" + settings.port() + " validada com sucesso.");
        } catch (Exception ex) {
            return new DnsConnectionTestResult(false, "Erro ao conectar no servidor DNS: " + ex.getMessage());
        }
    }

    private SimpleResolver buildResolver(DnsProperties settings) throws UnknownHostException {
        SimpleResolver resolver = new SimpleResolver(InetAddress.getByName(settings.server().trim()));
        resolver.setPort(settings.port() > 0 ? settings.port() : 53);
        int timeoutMs = settings.timeoutMs() > 0 ? settings.timeoutMs() : 3000;
        resolver.setTimeout(Duration.ofMillis(timeoutMs));
        return resolver;
    }

    private static String stripTrailingDot(String value) {
        if (value == null) {
            return null;
        }
        return value.endsWith(".") ? value.substring(0, value.length() - 1) : value;
    }

    /** Exceção lançada quando ocorre timeout ou falha de transporte na consulta DNS. */
    public static class DnsLookupException extends RuntimeException {
        public DnsLookupException(String message) {
            super(message);
        }

        public DnsLookupException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
