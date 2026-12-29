package com.parkpulse.integration.dns;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.service.AdConnectorConfigService;
import io.cloudsoft.winrm4j.client.WinRmClientContext;
import io.cloudsoft.winrm4j.winrm.WinRmTool;
import io.cloudsoft.winrm4j.winrm.WinRmToolResponse;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.apache.http.client.config.AuthSchemes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Implementação de {@link DnsManagerClient} que consulta diretamente o DNS Manager do Domain Controller
 * via WinRM (preferencialmente HTTPS na porta 5986 com autenticação NTLM) executando PowerShell.
 */
@Component
public class WinRmDnsManagerClient implements DnsManagerClient {

    private static final Logger log = LoggerFactory.getLogger(WinRmDnsManagerClient.class);
    private static final Pattern SAFE_DNS_TOKEN = Pattern.compile("^[A-Za-z0-9._-]+$");
    private static final Pattern SAFE_IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");

    private final AdConnectorConfigService adConnectorConfigService;
    private final ObjectMapper objectMapper;

    public WinRmDnsManagerClient(
            AdConnectorConfigService adConnectorConfigService,
            ObjectMapper objectMapper) {
        this.adConnectorConfigService = adConnectorConfigService;
        this.objectMapper = objectMapper;
    }

    @Override
    public Map<String, List<DnsManagerRecord>> fetchZoneARecords(DnsProperties settings) {
        String zone = validateZone(settings);
        Credentials creds = resolveCredentials(settings)
                .orElseThrow(() -> new DnsManagerException(
                        "Credenciais WinRM não configuradas (nem no conector DNS nem no conector AD)."));
        String script = buildZoneQueryScript(zone);
        WinRmCommandResult response = executePowerShell(settings, creds.username(), creds.password(), script);
        if (response.statusCode() != 0) {
            throw new DnsManagerException("Falha ao consultar zona DNS '" + zone + "' no DNS Manager: "
                    + summarizeError(response));
        }
        List<DnsManagerRecord> records = parseRecordsJson(response.stdOut());
        Map<String, List<DnsManagerRecord>> grouped = new LinkedHashMap<>();
        for (DnsManagerRecord record : records) {
            String key = normalizeShortHost(record.hostName(), zone);
            if (key == null) {
                continue;
            }
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(record);
        }
        return grouped;
    }

    @Override
    public List<DnsManagerRecord> fetchHostARecords(String hostname, DnsProperties settings) {
        String zone = validateZone(settings);
        String shortHost = normalizeShortHost(hostname, zone);
        if (shortHost == null || !SAFE_DNS_TOKEN.matcher(shortHost).matches()) {
            throw new DnsManagerException("Hostname inválido para consulta no DNS Manager: " + hostname);
        }
        Credentials creds = resolveCredentials(settings)
                .orElseThrow(() -> new DnsManagerException(
                        "Credenciais WinRM não configuradas (nem no conector DNS nem no conector AD)."));
        String script = buildHostQueryScript(zone, shortHost);
        WinRmCommandResult response = executePowerShell(settings, creds.username(), creds.password(), script);
        if (response.statusCode() != 0) {
            throw new DnsManagerException("Falha ao consultar host '" + shortHost + "' no DNS Manager: "
                    + summarizeError(response));
        }
        return parseRecordsJson(response.stdOut());
    }

    @Override
    public void removeHostARecord(String hostname, String ipAddress, DnsProperties settings) {
        String zone = validateZone(settings);
        String shortHost = normalizeShortHost(hostname, zone);
        if (shortHost == null || !SAFE_DNS_TOKEN.matcher(shortHost).matches()) {
            throw new DnsManagerException("Hostname inválido para exclusão no DNS Manager: " + hostname);
        }
        String ip = trimToNull(ipAddress);
        if (ip == null || !SAFE_IPV4.matcher(ip).matches()) {
            throw new DnsManagerException("Endereço IPv4 inválido para exclusão no DNS Manager: " + ipAddress);
        }
        Credentials creds = resolveCredentials(settings)
                .orElseThrow(() -> new DnsManagerException(
                        "Credenciais WinRM não configuradas (nem no conector DNS nem no conector AD)."));
        String script = buildRemoveHostARecordScript(zone, shortHost, ip);
        WinRmCommandResult response = executePowerShell(settings, creds.username(), creds.password(), script);
        if (response.statusCode() != 0) {
            throw new DnsManagerException("Falha ao remover registro DNS '" + shortHost + "' (" + ip + "): "
                    + summarizeError(response));
        }
    }

    @Override
    public DnsConnectionTestResult testConnection(DnsProperties settings) {
        if (settings == null || !settings.isConfigured()) {
            return new DnsConnectionTestResult(false, "Informe o endereço do servidor DNS.");
        }
        String zone = settings.normalizedDefaultZone();
        if (zone == null || !SAFE_DNS_TOKEN.matcher(zone).matches()) {
            return new DnsConnectionTestResult(false,
                    "Informe uma Zona / Domínio Padrão válida para validar o DNS Manager via WinRM.");
        }
        Optional<Credentials> credsOpt = resolveCredentials(settings);
        if (credsOpt.isEmpty()) {
            return new DnsConnectionTestResult(false,
                    "Informe usuário e senha WinRM (ou configure as credenciais no conector AD).");
        }
        Credentials creds = credsOpt.get();
        try {
            String script = "Get-DnsServerZone -Name '" + zone + "' | Select-Object -ExpandProperty ZoneName";
            WinRmCommandResult response = executePowerShell(settings, creds.username(), creds.password(), script);
            if (response.statusCode() != 0) {
                return new DnsConnectionTestResult(false,
                        "Falha ao validar zona '" + zone + "' via WinRM: " + summarizeError(response));
            }
            String protocol = settings.winrmUseHttps() ? "HTTPS" : "HTTP";
            return new DnsConnectionTestResult(true,
                    "Conexão WinRM " + protocol + " com DNS Manager (" + settings.server() + ":"
                            + settings.effectiveWinrmPort() + ") e zona '" + zone + "' validada com sucesso.");
        } catch (RuntimeException ex) {
            String message = WinRmErrorFormatter.format(ex);
            log.warn("Erro ao testar conexão WinRM com DNS Manager {}: {}", settings.server(), message);
            return new DnsConnectionTestResult(false,
                    "Erro ao conectar no DNS Manager via WinRM: " + message);
        }
    }

    /** Executa um script PowerShell no servidor remoto via WinRM NTLM. */
    protected WinRmCommandResult executePowerShell(
            DnsProperties settings,
            String username,
            String password,
            String script) {
        ParsedUsername parsed = parseDomainAndUsername(username);
        if (settings.winrmUseHttps() && settings.winrmTrustAllCerts()) {
            return TrustAllAsyncHttpConduitFactory.executePowerShell(settings, parsed, password, script);
        }
        WinRmClientContext context = WinRmClientContext.newInstance();
        try {
            WinRmTool tool = createToolBuilder(settings, parsed, password, context).build();
            WinRmToolResponse response = tool.executePs(script);
            return new WinRmCommandResult(
                    response.getStatusCode(),
                    response.getStdOut(),
                    response.getStdErr());
        } finally {
            context.shutdown();
        }
    }

    /**
     * Cria o {@link WinRmTool.Builder} sem sobrescrever {@code sslContext} nem {@code hostnameVerifier},
     * pois no {@code winrm4j-client 0.12.3} esses campos substituem o {@code TLSClientParameters}
     * configurado por {@code disableCertificateChecks(true)}.
     */
    WinRmTool.Builder createToolBuilder(
            DnsProperties settings,
            ParsedUsername parsed,
            String password,
            WinRmClientContext context) {
        return WinRmTool.Builder.builder(
                        settings.server().trim(), parsed.domain(), parsed.username(), password)
                .port(settings.effectiveWinrmPort())
                .useHttps(settings.winrmUseHttps())
                .disableCertificateChecks(settings.winrmTrustAllCerts())
                .authenticationScheme(AuthSchemes.NTLM)
                .context(context);
    }

    /** Retorna a mensagem da causa raiz mais profunda de uma exceção. */
    static String rootCauseMessage(Throwable ex) {
        Throwable current = ex;
        String lastMessage = trimToNull(current.getMessage());
        int depth = 0;
        while (current.getCause() != null && current.getCause() != current && depth < 20) {
            current = current.getCause();
            String msg = trimToNull(current.getMessage());
            if (msg != null) {
                lastMessage = msg;
            }
            depth++;
        }
        return lastMessage != null ? lastMessage : current.getClass().getSimpleName();
    }

    Optional<Credentials> resolveCredentials(DnsProperties settings) {
        String user = trimToNull(settings.winrmUsername());
        String pass = trimToNull(settings.winrmPassword());
        if (user != null && pass != null) {
            return Optional.of(new Credentials(user, pass));
        }
        Optional<AdConnectionSettings> adSettings = adConnectorConfigService.resolveRuntimeSettings();
        if (adSettings.isPresent()) {
            String adUser = trimToNull(adSettings.get().bindDn());
            String adPass = trimToNull(adSettings.get().bindPassword());
            if (adUser != null && adPass != null) {
                return Optional.of(new Credentials(adUser, adPass));
            }
        }
        return Optional.empty();
    }

    List<DnsManagerRecord> parseRecordsJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(json.trim());
            List<DnsManagerRecord> records = new ArrayList<>();
            if (root.isArray()) {
                for (JsonNode node : root) {
                    DnsManagerRecord rec = toRecord(node);
                    if (rec != null) {
                        records.add(rec);
                    }
                }
            } else if (root.isObject()) {
                DnsManagerRecord rec = toRecord(root);
                if (rec != null) {
                    records.add(rec);
                }
            }
            return List.copyOf(records);
        } catch (Exception ex) {
            throw new DnsManagerException("Falha ao interpretar JSON retornado pelo DNS Manager: " + ex.getMessage(), ex);
        }
    }

    private static DnsManagerRecord toRecord(JsonNode node) {
        String hostName = textOrNull(node, "HostName");
        String ip = textOrNull(node, "Ip");
        if (hostName == null || ip == null) {
            return null;
        }
        Instant timestamp = null;
        String tsText = textOrNull(node, "Timestamp");
        if (tsText != null) {
            try {
                timestamp = Instant.parse(tsText);
            } catch (DateTimeParseException ignored) {
                timestamp = null;
            }
        }
        return new DnsManagerRecord(hostName, ip, timestamp);
    }

    static String buildZoneQueryScript(String zone) {
        return "Get-DnsServerResourceRecord -ZoneName '" + zone + "' -RRType A | "
                + "ForEach-Object { [PSCustomObject]@{ "
                + "HostName = $_.HostName; "
                + "Ip = $_.RecordData.IPv4Address.IPAddressToString; "
                + "Timestamp = if ($_.Timestamp) { $_.Timestamp.ToUniversalTime().ToString('o') } else { $null } "
                + "} } | ConvertTo-Json -Compress";
    }

    static String buildHostQueryScript(String zone, String shortHost) {
        return "Get-DnsServerResourceRecord -ZoneName '" + zone + "' -Name '" + shortHost
                + "' -RRType A -ErrorAction SilentlyContinue | "
                + "ForEach-Object { [PSCustomObject]@{ "
                + "HostName = $_.HostName; "
                + "Ip = $_.RecordData.IPv4Address.IPAddressToString; "
                + "Timestamp = if ($_.Timestamp) { $_.Timestamp.ToUniversalTime().ToString('o') } else { $null } "
                + "} } | ConvertTo-Json -Compress";
    }

    static String buildRemoveHostARecordScript(String zone, String shortHost, String ip) {
        return "Remove-DnsServerResourceRecord -ZoneName '" + zone + "' -Name '" + shortHost
                + "' -RRType A -RecordData '" + ip + "' -Force";
    }

    static String normalizeShortHost(String hostName, String zone) {
        if (hostName == null || hostName.isBlank()) {
            return null;
        }
        String value = hostName.trim().toLowerCase(Locale.ROOT);
        while (value.endsWith(".")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.isEmpty() || "@".equals(value)) {
            return null;
        }
        if (zone != null && !zone.isBlank()) {
            String suffix = "." + zone.trim().toLowerCase(Locale.ROOT);
            if (value.endsWith(suffix)) {
                value = value.substring(0, value.length() - suffix.length());
            }
        }
        int dot = value.indexOf('.');
        if (dot > 0) {
            value = value.substring(0, dot);
        }
        return value.isEmpty() ? null : value;
    }

    private static String validateZone(DnsProperties settings) {
        if (settings == null || !settings.isConfigured()) {
            throw new DnsManagerException("Servidor DNS não configurado.");
        }
        String zone = settings.normalizedDefaultZone();
        if (zone == null || !SAFE_DNS_TOKEN.matcher(zone).matches()) {
            throw new DnsManagerException("Zona DNS padrão ausente ou inválida para consulta no DNS Manager.");
        }
        return zone;
    }

    private static String summarizeError(WinRmCommandResult response) {
        String err = trimToNull(response.stdErr());
        if (err != null) {
            return err;
        }
        String out = trimToNull(response.stdOut());
        return out != null ? out : "código de saída " + response.statusCode();
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return trimToNull(value.asText());
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Separa domínio e usuário para autenticação NTLM nos formatos {@code DOMINIO\\usuario} ou {@code usuario@dominio}. */
    static ParsedUsername parseDomainAndUsername(String rawUsername) {
        String trimmed = trimToNull(rawUsername);
        if (trimmed == null) {
            return new ParsedUsername(null, "");
        }
        int slash = trimmed.indexOf('\\');
        if (slash > 0 && slash < trimmed.length() - 1) {
            String domain = trimToNull(trimmed.substring(0, slash));
            String user = trimToNull(trimmed.substring(slash + 1));
            if (domain != null && user != null) {
                return new ParsedUsername(domain, user);
            }
        }
        int at = trimmed.indexOf('@');
        if (at > 0 && at < trimmed.length() - 1) {
            String user = trimToNull(trimmed.substring(0, at));
            String domain = trimToNull(trimmed.substring(at + 1));
            if (domain != null && user != null) {
                return new ParsedUsername(domain, user);
            }
        }
        return new ParsedUsername(null, trimmed);
    }

    /** Par domínio/usuário extraído para o builder do WinRM NTLM. */
    record ParsedUsername(String domain, String username) {}

    /** Resultado simplificado de execução PowerShell via WinRM. */
    record WinRmCommandResult(int statusCode, String stdOut, String stdErr) {}

    /** Credenciais efetivas utilizadas na autenticação WinRM. */
    record Credentials(String username, String password) {}

    /** Exceção lançada em falhas de consulta ou parsing do DNS Manager via WinRM. */
    public static class DnsManagerException extends RuntimeException {
        public DnsManagerException(String message) {
            super(message);
        }

        public DnsManagerException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
