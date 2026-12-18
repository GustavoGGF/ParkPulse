package com.parkpulse.service;

import com.parkpulse.domain.DnsConnectorConfig;
import com.parkpulse.integration.dns.DnsConnectionTestResult;
import com.parkpulse.integration.dns.DnsLookupClient;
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
    private final Clock clock;

    public DnsConnectorConfigService(
            DnsConnectorConfigRepository repository,
            DnsProperties envProperties,
            DnsLookupClient lookupClient,
            Clock clock) {
        this.repository = repository;
        this.envProperties = envProperties;
        this.lookupClient = lookupClient;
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
            return form;
        }
        form.setEnabled(envProperties.enabled());
        form.setServer(envProperties.server() == null ? "" : envProperties.server());
        form.setPort(envProperties.port() > 0 ? envProperties.port() : 53);
        form.setDefaultZone(envProperties.defaultZone() == null ? "" : envProperties.defaultZone());
        form.setReverseSubnets(envProperties.reverseSubnets() == null ? "" : envProperties.reverseSubnets());
        form.setTimeoutMs(envProperties.timeoutMs() > 0 ? envProperties.timeoutMs() : 3000);
        return form;
    }

    /** Persiste a configuração do conector DNS no banco de dados. */
    @Transactional
    public void save(DnsConnectorForm form) {
        Optional<DnsConnectorConfig> existing = repository.findTopByOrderByIdAsc();
        String server = form.getServer() == null ? "" : form.getServer().trim();
        String defaultZone = trimToNull(form.getDefaultZone());
        String reverseSubnets = trimToNull(form.getReverseSubnets());
        if (existing.isPresent()) {
            existing.get().update(
                    form.isEnabled(),
                    server,
                    form.getPort(),
                    defaultZone,
                    reverseSubnets,
                    form.getTimeoutMs(),
                    clock.instant());
            repository.save(existing.get());
            return;
        }
        repository.save(new DnsConnectorConfig(
                form.isEnabled(),
                server,
                form.getPort(),
                defaultZone,
                reverseSubnets,
                form.getTimeoutMs(),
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
                    cfg.getTimeoutMs());
            return props.isConfigured() ? Optional.of(props) : Optional.empty();
        }
        if (envProperties.enabled() && envProperties.isConfigured()) {
            return Optional.of(envProperties);
        }
        return Optional.empty();
    }

    /** Executa teste de conectividade com o servidor DNS informado no formulário. */
    public DnsConnectionTestResult testConnection(DnsConnectorForm form) {
        DnsProperties props = new DnsProperties(
                form.isEnabled(),
                form.getServer(),
                form.getPort(),
                form.getDefaultZone(),
                form.getReverseSubnets(),
                form.getTimeoutMs());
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
