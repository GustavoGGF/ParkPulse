package com.parkpulse.integration.dns;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WinRmErrorFormatterTest {

    @Test
    void appendsCertificateHintForPkixErrors() {
        RuntimeException pkix = new RuntimeException(
                "failed task", new IllegalStateException("PKIX path building failed"));
        assertThat(WinRmErrorFormatter.format(pkix))
                .startsWith("Certificado HTTPS do servidor não é confiável.")
                .contains("Aceitar certificado interno")
                .contains("/app/certs")
                .contains("failed task")
                .contains("PKIX path building failed");

        RuntimeException path = new RuntimeException("unable to find valid certification path to requested target");
        assertThat(WinRmErrorFormatter.format(path))
                .startsWith("Certificado HTTPS do servidor não é confiável.")
                .contains("Aceitar certificado interno")
                .contains("/app/certs")
                .contains("unable to find valid certification path to requested target");
    }

    @Test
    void appendsHostnameHintWhenCertificateSubjectDoesNotMatch() {
        RuntimeException ex = new RuntimeException(
                "Host name '10.1.1.18' does not match the certificate subject provided by the peer");
        assertThat(WinRmErrorFormatter.format(ex))
                .startsWith("O endereço informado não corresponde ao certificado HTTPS do servidor.")
                .contains("FQDN")
                .contains("Aceitar certificado interno")
                .contains("does not match the certificate subject");
    }

    @Test
    void appendsAuthHintForAuthorizationLoopDetected() {
        RuntimeException ex = new RuntimeException(
                "Invalid credentials (Authorization loop detected on Conduit)");
        assertThat(WinRmErrorFormatter.format(ex))
                .startsWith("Falha de autenticação no WinRM.")
                .contains("DOMINIO\\usuario")
                .contains("Remote Management Users")
                .contains("Authorization loop detected");
    }

    @Test
    void appendsMaxShellsHintWhenConcurrentShellLimitIsExceeded() {
        RuntimeException ex = new RuntimeException(
                "The WS-Management service cannot process the request. "
                        + "The maximum number of concurrent shells for this user has been exceeded. "
                        + "Close existing shells or raise the quota for this user.");
        assertThat(WinRmErrorFormatter.format(ex))
                .startsWith("Limite de shells WinRM simultâneos atingido para este usuário no servidor DNS.")
                .contains("MaxShellsPerUser")
                .contains("maximum number of concurrent shells");
    }

    @Test
    void returnsRawMessageOrClassNameForGenericErrors() {
        assertThat(WinRmErrorFormatter.format(new RuntimeException("Connection timed out")))
                .isEqualTo("Connection timed out");
        assertThat(WinRmErrorFormatter.format(new RuntimeException()))
                .isEqualTo("RuntimeException");
    }
}
