package com.parkpulse.service;

import com.parkpulse.domain.DnsConnectorConfig;
import com.parkpulse.integration.dns.DnsConnectionTestResult;
import com.parkpulse.integration.dns.DnsLookupClient;
import com.parkpulse.integration.dns.DnsManagerClient;
import com.parkpulse.integration.dns.DnsProperties;
import com.parkpulse.repository.DnsConnectorConfigRepository;
import com.parkpulse.web.DnsConnectorForm;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serviço responsável por gerenciar a configuração do conector DNS (banco de dados com fallback para env vars).
 */
@Service
public class DnsConnectorConfigService {

    private final DnsConnectorConfigRepository repository;
    private final DnsProperties envProperties;
    private final DnsLookupClient lookupClient;
    private final DnsManagerClient dnsManagerClient;
    private final Clock clock;

    public DnsConnectorConfigService(
            DnsConnectorConfigRepository repository,
            DnsProperties envProperties,
            DnsLookupClient lookupClient,
            DnsManagerClient dnsManagerClient,
            Clock clock) {
        this.repository = repository;
        this.envProperties = envProperties;
        this.lookupClient = lookupClient;
        this.dnsManagerClient = dnsManagerClient;
        this.clock = clock;
    }

    /** Retorna os dados atuais para preenchimento do formulário de configuração DNS. */
    @Transactional(readOnly = true)
    public DnsConnectorForm getForm() {
        DnsConnectorForm form = new DnsConnectorForm();
        Optional<DnsConnectorConfig> saved = repository.findTopByOrderByIdAsc();
        if (saved.isPresent()) {
            DnsConnectorConfig cfg = saved.get();
            form.setEnabled(cfg.isEnabled());
            form.setServer(cfg.getServer());
            form.setPort(cfg.getPort());
            form.setDefaultZone(cfg.getDefaultZone() == null ? "" : cfg.getDefaultZone());
            form.setReverseSubnets(cfg.getReverseSubnets() == null ? "" : cfg.getReverseSubnets());
            form.setTimeoutMs(cfg.getTimeoutMs());
            form.setWinrmEnabled(cfg.isWinrmEnabled());
            form.setWinrmPort(cfg.getWinrmPort() > 0 ? cfg.getWinrmPort() : (cfg.isWinrmUseHttps() ? 5986 : 5985));
            form.setWinrmUseHttps(cfg.isWinrmUseHttps());
            form.setWinrmUsername(cfg.getWinrmUsername() == null ? "" : cfg.getWinrmUsername());
            form.setWinrmPassword("");
            form.setWinrmTrustAllCerts(cfg.isWinrmTrustAllCerts());
            form.setHasSavedWinrmPassword(cfg.getWinrmPassword() != null && !cfg.getWinrmPassword().isBlank());
            return form;
        }
        form.setEnabled(envProperties.enabled());
        form.setServer(envProperties.server() == null ? "" : envProperties.server());
        form.setPort(envProperties.port() > 0 ? envProperties.port() : 53);
        form.setDefaultZone(envProperties.defaultZone() == null ? "" : envProperties.defaultZone());
        form.setReverseSubnets(envProperties.reverseSubnets() == null ? "" : envProperties.reverseSubnets());
        form.setTimeoutMs(envProperties.timeoutMs() > 0 ? envProperties.timeoutMs() : 3000);
        form.setWinrmEnabled(envProperties.winrmEnabled());
        form.setWinrmPort(envProperties.effectiveWinrmPort());
        form.setWinrmUseHttps(envProperties.winrmUseHttps());
        form.setWinrmUsername(envProperties.winrmUsername() == null ? "" : envProperties.winrmUsername());
        form.setWinrmPassword("");
        form.setWinrmTrustAllCerts(envProperties.winrmTrustAllCerts());
        form.setHasSavedWinrmPassword(envProperties.winrmPassword() != null && !envProperties.winrmPassword().isBlank());
        return form;
    }

    /** Persiste a configuração do conector DNS no banco de dados. */
    @Transactional
    public void save(DnsConnectorForm form) {
        Optional<DnsConnectorConfig> existing = repository.findTopByOrderByIdAsc();
        String server = form.getServer() == null ? "" : form.getServer().trim();
        String defaultZone = trimToNull(form.getDefaultZone());
        String reverseSubnets = trimToNull(form.getReverseSubnets());
        String winrmUsername = trimToNull(form.getWinrmUsername());
        String providedPassword = trimToNull(form.getWinrmPassword());

        if (existing.isPresent()) {
            DnsConnectorConfig cfg = existing.get();
            String effectivePassword = providedPassword != null ? providedPassword : cfg.getWinrmPassword();
            cfg.update(
                    form.isEnabled(),
                    server,
                    form.getPort(),
                    defaultZone,
                    reverseSubnets,
                    form.getTimeoutMs(),
                    form.isWinrmEnabled(),
                    form.getWinrmPort(),
                    form.isWinrmUseHttps(),
                    winrmUsername,
                    effectivePassword,
                    form.isWinrmTrustAllCerts(),
                    clock.instant());
            repository.save(cfg);
            return;
        }
        String effectivePassword = providedPassword != null ? providedPassword : trimToNull(envProperties.winrmPassword());
        repository.save(new DnsConnectorConfig(
                form.isEnabled(),
                server,
                form.getPort(),
                defaultZone,
                reverseSubnets,
                form.getTimeoutMs(),
                form.isWinrmEnabled(),
                form.getWinrmPort(),
                form.isWinrmUseHttps(),
                winrmUsername,
                effectivePassword,
                form.isWinrmTrustAllCerts(),
                clock.instant()));
    }

    /** Indica se o conector DNS está habilitado e devidamente configurado. */
    @Transactional(readOnly = true)
    public boolean isEnabled() {
        return resolveRuntimeSettings().isPresent();
    }

    /** Resolve as configurações ativas do DNS (banco de dados ou fallback para variáveis de ambiente). */
    @Transactional(readOnly = true)
    public Optional<DnsProperties> resolveRuntimeSettings() {
        Optional<DnsConnectorConfig> saved = repository.findTopByOrderByIdAsc();
        if (saved.isPresent()) {
            DnsConnectorConfig cfg = saved.get();
            if (!cfg.isEnabled()) {
                return Optional.empty();
            }
            DnsProperties props = new DnsProperties(
                    true,
                    cfg.getServer(),
                    cfg.getPort(),
                    cfg.getDefaultZone(),
                    cfg.getReverseSubnets(),
                    cfg.getTimeoutMs(),
                    cfg.isWinrmEnabled(),
                    cfg.getWinrmPort(),
                    cfg.isWinrmUseHttps(),
                    cfg.getWinrmUsername(),
                    cfg.getWinrmPassword(),
                    cfg.isWinrmTrustAllCerts());
            return props.isConfigured() ? Optional.of(props) : Optional.empty();
        }
        if (envProperties.enabled() && envProperties.isConfigured()) {
            return Optional.of(envProperties);
        }
        return Optional.empty();
    }

    /** Executa teste de conectividade usando exclusivamente a configuração salva (ou fallback de env vars). */
    @Transactional(readOnly = true)
    public DnsConnectionTestResult testSavedConnection() {
        DnsProperties props = repository.findTopByOrderByIdAsc()
                .map(cfg -> new DnsProperties(
                        true,
                        cfg.getServer(),
                        cfg.getPort(),
                        cfg.getDefaultZone(),
                        cfg.getReverseSubnets(),
                        cfg.getTimeoutMs(),
                        cfg.isWinrmEnabled(),
                        cfg.getWinrmPort(),
                        cfg.isWinrmUseHttps(),
                        cfg.getWinrmUsername(),
                        cfg.getWinrmPassword(),
                        cfg.isWinrmTrustAllCerts()))
                .orElse(envProperties);
        if (props == null || !props.isConfigured()) {
            return new DnsConnectionTestResult(false, "Salve a configuração do DNS antes de testar a conexão.");
        }
        if (props.winrmEnabled()) {
            return dnsManagerClient.testConnection(props);
        }
        return lookupClient.testConnection(props);
    }

    /** Executa teste de conectividade com o servidor DNS ou DNS Manager (WinRM) informado no formulário. */
    @Transactional(readOnly = true)
    public DnsConnectionTestResult testConnection(DnsConnectorForm form) {
        String effectivePassword = trimToNull(form.getWinrmPassword());
        if (effectivePassword == null) {
            effectivePassword = repository.findTopByOrderByIdAsc()
                    .map(DnsConnectorConfig::getWinrmPassword)
                    .orElseGet(() -> trimToNull(envProperties.winrmPassword()));
        }
        DnsProperties props = new DnsProperties(
                form.isEnabled(),
                form.getServer(),
                form.getPort(),
                form.getDefaultZone(),
                form.getReverseSubnets(),
                form.getTimeoutMs(),
                form.isWinrmEnabled(),
                form.getWinrmPort(),
                form.isWinrmUseHttps(),
                trimToNull(form.getWinrmUsername()),
                effectivePassword,
                form.isWinrmTrustAllCerts());
        if (form.isWinrmEnabled()) {
            return dnsManagerClient.testConnection(props);
        }
        return lookupClient.testConnection(props);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
