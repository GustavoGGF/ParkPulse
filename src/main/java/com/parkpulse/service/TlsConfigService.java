package com.parkpulse.service;

import com.parkpulse.domain.TlsConfig;
import com.parkpulse.repository.TlsConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.TlsConfigForm;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gerencia a configuração de SSL/TLS (HTTPS) da aplicação, validando certificados X.509 PEM,
 * criptografando a chave privada em banco e exportando os arquivos para o volume compartilhado com o Nginx.
 */
@Service
public class TlsConfigService {

    private static final Logger log = LoggerFactory.getLogger(TlsConfigService.class);
    private static final String ENV_FILE = "tls.env";
    private static final String CERT_FILE = "tls.crt";
    private static final String KEY_FILE = "tls.key";

    private final TlsConfigRepository repository;
    private final SecretCipherService secretCipherService;
    private final Clock clock;
    private final String exportDir;

    public TlsConfigService(
            TlsConfigRepository repository,
            SecretCipherService secretCipherService,
            Clock clock,
            @Value("${parkpulse.tls.export-dir:}") String exportDir) {
        this.repository = repository;
        this.secretCipherService = secretCipherService;
        this.clock = clock;
        this.exportDir = exportDir == null ? "" : exportDir.trim();
    }

    /** Retorna o formulário populado com o estado atual da configuração TLS (sem expor a chave privada). */
    @Transactional(readOnly = true)
    public TlsConfigForm getForm() {
        TlsConfigForm form = new TlsConfigForm();
        Optional<TlsConfig> opt = repository.findById(TlsConfig.SINGLETON_ID);
        if (opt.isEmpty()) {
            return form;
        }
        TlsConfig entity = opt.get();
        form.setEnabled(entity.isEnabled());
        form.setRedirectHttp(entity.isRedirectHttp());
        form.setHttpsPublicPort(entity.getHttpsPublicPort());
        form.setHasCertificate(hasText(entity.getCertificatePem()));
        form.setHasPrivateKey(hasText(entity.getPrivateKeyEncrypted()));
        form.setSubjectCn(entity.getSubjectCn());
        form.setIssuerCn(entity.getIssuerCn());
        form.setNotBefore(entity.getNotBefore());
        form.setNotAfter(entity.getNotAfter());
        form.setExpired(entity.getNotAfter() != null && entity.getNotAfter().isBefore(clock.instant()));
        return form;
    }

    /** Salva e valida a configuração TLS, importando certificado e chave privada quando fornecidos. */
    @Transactional
    public TlsConfig save(TlsConfigForm form, String uploadedCertPem, String uploadedKeyPem) {
        if (form.getHttpsPublicPort() < 1 || form.getHttpsPublicPort() > 65535) {
            throw new IllegalArgumentException("A porta pública HTTPS deve estar entre 1 e 65535.");
        }

        TlsConfig entity = repository.findById(TlsConfig.SINGLETON_ID).orElseGet(TlsConfig::new);
        entity.setId(TlsConfig.SINGLETON_ID);

        String newCertPem = firstNonBlank(uploadedCertPem, form.getCertificatePem());
        String newKeyPem = firstNonBlank(uploadedKeyPem, form.getPrivateKeyPem());

        if (newCertPem != null) {
            String trimmedCert = newCertPem.trim();
            X509Certificate cert = parseCertificate(trimmedCert);
            entity.setCertificatePem(trimmedCert);
            entity.setSubjectCn(cert.getSubjectX500Principal().getName());
            entity.setIssuerCn(cert.getIssuerX500Principal().getName());
            entity.setNotBefore(cert.getNotBefore().toInstant());
            entity.setNotAfter(cert.getNotAfter().toInstant());
        } else if (form.isEnabled() && hasText(entity.getCertificatePem())) {
            parseCertificate(entity.getCertificatePem());
        }

        if (newKeyPem != null) {
            String trimmedKey = newKeyPem.trim();
            validatePrivateKeyPem(trimmedKey);
            entity.setPrivateKeyEncrypted(secretCipherService.encrypt(trimmedKey));
        }

        if (form.isEnabled() && (!hasText(entity.getCertificatePem()) || !hasText(entity.getPrivateKeyEncrypted()))) {
            throw new IllegalArgumentException(
                    "Para habilitar o TLS, importe o certificado (.crt/.pem) e a chave privada (.key/.pem).");
        }

        entity.setEnabled(form.isEnabled());
        entity.setRedirectHttp(form.isEnabled() && form.isRedirectHttp());
        entity.setHttpsPublicPort(form.getHttpsPublicPort());
        entity.setUpdatedAt(Instant.now(clock));

        TlsConfig saved = repository.save(entity);
        exportToVolume(saved);
        return saved;
    }

    /** Remove o certificado e a chave privada salvos, desabilitando o TLS no Nginx. */
    @Transactional
    public void removeCertificate() {
        TlsConfig entity = repository.findById(TlsConfig.SINGLETON_ID).orElseGet(TlsConfig::new);
        entity.setId(TlsConfig.SINGLETON_ID);
        entity.setEnabled(false);
        entity.setRedirectHttp(false);
        entity.setCertificatePem(null);
        entity.setPrivateKeyEncrypted(null);
        entity.setSubjectCn(null);
        entity.setIssuerCn(null);
        entity.setNotBefore(null);
        entity.setNotAfter(null);
        entity.setUpdatedAt(Instant.now(clock));
        repository.save(entity);
        exportToVolume(entity);
    }

    /** Indica se o diretório de exportação para o Nginx ({@code PARKPULSE_TLS_EXPORT_DIR}) está configurado. */
    public boolean isExportConfigured() {
        return !exportDir.isEmpty();
    }

    /** Sincroniza os arquivos TLS no volume compartilhado quando a aplicação inicia. */
    @EventListener(ApplicationReadyEvent.class)
    public void syncOnStartup() {
        if (exportDir.isEmpty()) {
            return;
        }
        repository.findById(TlsConfig.SINGLETON_ID).ifPresent(entity -> {
            try {
                exportToVolume(entity);
            } catch (RuntimeException ex) {
                log.error("Failed to synchronize TLS configuration on startup: {}", ex.getMessage(), ex);
            }
        });
    }

    /** Exporta {@code tls.env} e, quando ativo, {@code tls.crt} e {@code tls.key} para o diretório configurado. */
    public void exportToVolume(TlsConfig entity) {
        if (exportDir.isEmpty()) {
            return;
        }
        Path dir = Path.of(exportDir);
        try {
            Files.createDirectories(dir);
            String envContent = "PARKPULSE_TLS_ENABLED=" + entity.isEnabled() + "\n"
                    + "PARKPULSE_TLS_REDIRECT=" + entity.isRedirectHttp() + "\n"
                    + "PARKPULSE_HTTPS_PUBLIC_PORT=" + entity.getHttpsPublicPort() + "\n";

            if (entity.isEnabled() && hasText(entity.getCertificatePem()) && hasText(entity.getPrivateKeyEncrypted())) {
                String decryptedKey = secretCipherService.decrypt(entity.getPrivateKeyEncrypted());
                writeAtomic(dir.resolve(CERT_FILE), entity.getCertificatePem() + "\n");
                writeAtomic(dir.resolve(KEY_FILE), decryptedKey + "\n");
            } else {
                Files.deleteIfExists(dir.resolve(CERT_FILE));
                Files.deleteIfExists(dir.resolve(KEY_FILE));
            }
            writeAtomic(dir.resolve(ENV_FILE), envContent);
            log.info("TLS configuration exported to {} (enabled={})", dir, entity.isEnabled());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to export TLS configuration to " + dir, ex);
        }
    }

    private static X509Certificate parseCertificate(String pem) {
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            ByteArrayInputStream in = new ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8));
            return (X509Certificate) factory.generateCertificate(in);
        } catch (CertificateException ex) {
            throw new IllegalArgumentException("Certificado PEM inválido: " + ex.getMessage(), ex);
        }
    }

    private static void validatePrivateKeyPem(String pem) {
        if (!pem.contains("-----BEGIN") || !pem.contains("PRIVATE KEY-----")) {
            throw new IllegalArgumentException("Chave privada PEM inválida.");
        }
    }

    private static void writeAtomic(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static String firstNonBlank(String first, String second) {
        if (hasText(first)) {
            return first;
        }
        return hasText(second) ? second : null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
