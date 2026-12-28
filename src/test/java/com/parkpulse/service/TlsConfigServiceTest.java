package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.TlsConfig;
import com.parkpulse.repository.TlsConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.TlsConfigForm;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TlsConfigServiceTest {

    private static String validCertPem;
    private static String validKeyPem;

    @Mock
    private TlsConfigRepository repository;

    private SecretCipherService cipherService;
    private Clock clock;

    @TempDir
    Path tempDir;

    private TlsConfigService service;

    @BeforeAll
    static void generateTestCertificate() throws Exception {
        Path dir = Files.createTempDirectory("parkpulse-tls-test");
        Path cert = dir.resolve("tls.crt");
        Path key = dir.resolve("tls.key");
        Process process = new ProcessBuilder(
                "openssl", "req", "-x509", "-nodes", "-newkey", "rsa:2048",
                "-keyout", key.toString(),
                "-out", cert.toString(),
                "-days", "30",
                "-subj", "/CN=test.parkpulse.local")
                .redirectErrorStream(true)
                .start();
        int exit = process.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("openssl failed with exit code " + exit);
        }
        validCertPem = Files.readString(cert, StandardCharsets.UTF_8);
        validKeyPem = Files.readString(key, StandardCharsets.UTF_8);
        Files.deleteIfExists(cert);
        Files.deleteIfExists(key);
        Files.deleteIfExists(dir);
    }

    @BeforeEach
    void setUp() {
        cipherService = new SecretCipherService("test-encryption-key-for-tls");
        clock = Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC);
        service = new TlsConfigService(repository, cipherService, clock, tempDir.toString());
    }

    @Test
    void getFormReturnsDefaultsWhenNoRecordExists() {
        when(repository.findById(TlsConfig.SINGLETON_ID)).thenReturn(Optional.empty());

        TlsConfigForm form = service.getForm();

        assertThat(form.isEnabled()).isFalse();
        assertThat(form.isRedirectHttp()).isFalse();
        assertThat(form.getHttpsPublicPort()).isEqualTo(8443);
        assertThat(form.isHasCertificate()).isFalse();
        assertThat(form.isHasPrivateKey()).isFalse();
    }

    @Test
    void saveValidCertificateExportsFilesAndEncryptsKey() throws IOException {
        when(repository.findById(TlsConfig.SINGLETON_ID)).thenReturn(Optional.empty());
        when(repository.save(any(TlsConfig.class))).thenAnswer(inv -> inv.getArgument(0));

        TlsConfigForm form = new TlsConfigForm();
        form.setEnabled(true);
        form.setRedirectHttp(true);
        form.setHttpsPublicPort(8443);

        TlsConfig saved = service.save(form, validCertPem, validKeyPem);

        assertThat(saved.isEnabled()).isTrue();
        assertThat(saved.isRedirectHttp()).isTrue();
        assertThat(saved.getSubjectCn()).contains("test.parkpulse.local");
        assertThat(saved.getPrivateKeyEncrypted()).isNotEqualTo(validKeyPem.trim());
        assertThat(cipherService.decrypt(saved.getPrivateKeyEncrypted())).isEqualTo(validKeyPem.trim());

        assertThat(Files.readString(tempDir.resolve("tls.crt"))).contains("BEGIN CERTIFICATE");
        assertThat(Files.readString(tempDir.resolve("tls.key"))).contains("PRIVATE KEY");
        assertThat(Files.readString(tempDir.resolve("tls.env")))
                .contains("PARKPULSE_TLS_ENABLED=true")
                .contains("PARKPULSE_TLS_REDIRECT=true")
                .contains("PARKPULSE_HTTPS_PUBLIC_PORT=8443");
    }

    @Test
    void saveRejectsInvalidCertificatePem() {
        when(repository.findById(TlsConfig.SINGLETON_ID)).thenReturn(Optional.empty());

        TlsConfigForm form = new TlsConfigForm();
        form.setEnabled(true);
        form.setHttpsPublicPort(8443);

        assertThatThrownBy(() -> service.save(form, "not-a-cert", validKeyPem))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Certificado PEM inválido");
    }

    @Test
    void saveRejectsInvalidPrivateKeyPem() {
        when(repository.findById(TlsConfig.SINGLETON_ID)).thenReturn(Optional.empty());

        TlsConfigForm form = new TlsConfigForm();
        form.setEnabled(true);
        form.setHttpsPublicPort(8443);

        assertThatThrownBy(() -> service.save(form, validCertPem, "not-a-key"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Chave privada PEM inválida");
    }

    @Test
    void saveRejectsEnablingWithoutCertificateOrKey() {
        when(repository.findById(TlsConfig.SINGLETON_ID)).thenReturn(Optional.empty());

        TlsConfigForm form = new TlsConfigForm();
        form.setEnabled(true);
        form.setHttpsPublicPort(8443);

        assertThatThrownBy(() -> service.save(form, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Para habilitar o TLS");
    }

    @Test
    void removeCertificateClearsFieldsAndDeletesExportedFiles() throws IOException {
        Files.writeString(tempDir.resolve("tls.crt"), validCertPem);
        Files.writeString(tempDir.resolve("tls.key"), validKeyPem);

        TlsConfig existing = new TlsConfig();
        existing.setId(TlsConfig.SINGLETON_ID);
        existing.setEnabled(true);
        existing.setCertificatePem(validCertPem);
        existing.setPrivateKeyEncrypted(cipherService.encrypt(validKeyPem));

        when(repository.findById(TlsConfig.SINGLETON_ID)).thenReturn(Optional.of(existing));
        when(repository.save(any(TlsConfig.class))).thenAnswer(inv -> inv.getArgument(0));

        service.removeCertificate();

        assertThat(existing.isEnabled()).isFalse();
        assertThat(existing.getCertificatePem()).isNull();
        assertThat(existing.getPrivateKeyEncrypted()).isNull();
        assertThat(Files.exists(tempDir.resolve("tls.crt"))).isFalse();
        assertThat(Files.exists(tempDir.resolve("tls.key"))).isFalse();
        assertThat(Files.readString(tempDir.resolve("tls.env"))).contains("PARKPULSE_TLS_ENABLED=false");
    }

    @Test
    void isExportConfiguredReflectsExportDir() {
        assertThat(service.isExportConfigured()).isTrue();
        TlsConfigService localOnly = new TlsConfigService(repository, cipherService, clock, "   ");
        assertThat(localOnly.isExportConfigured()).isFalse();
    }

    @Test
    void syncOnStartupLogsAndSwallowsExportFailure() throws IOException {
        Path blockingFile = tempDir.resolve("not-a-dir");
        Files.writeString(blockingFile, "block");
        TlsConfigService failingService =
                new TlsConfigService(repository, cipherService, clock, blockingFile.toString());

        TlsConfig existing = new TlsConfig();
        existing.setId(TlsConfig.SINGLETON_ID);
        existing.setEnabled(false);
        when(repository.findById(TlsConfig.SINGLETON_ID)).thenReturn(Optional.of(existing));

        failingService.syncOnStartup();
    }
}
