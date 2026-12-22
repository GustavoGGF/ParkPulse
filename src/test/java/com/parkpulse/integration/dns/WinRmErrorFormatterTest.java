package com.parkpulse.integration.dns;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WinRmErrorFormatterTest {

    @Test
    void appendsCertificateHintForPkixErrors() {
        RuntimeException pkix = new RuntimeException(
                "failed task", new IllegalStateException("PKIX path building failed"));
        assertThat(WinRmErrorFormatter.format(pkix))
                .contains("failed task")
                .contains("PKIX path building failed")
                .contains("/app/certs");

        RuntimeException path = new RuntimeException("unable to find valid certification path to requested target");
        assertThat(WinRmErrorFormatter.format(path))
                .contains("/app/certs");
    }

    @Test
    void appendsHostnameHintWhenCertificateSubjectDoesNotMatch() {
        RuntimeException ex = new RuntimeException(
                "Host name '10.1.1.18' does not match the certificate subject provided by the peer");
        assertThat(WinRmErrorFormatter.format(ex))
                .contains("FQDN");
    }

    @Test
    void appendsAuthHintForAuthorizationLoopDetected() {
        RuntimeException ex = new RuntimeException(
                "Invalid credentials (Authorization loop detected on Conduit)");
        assertThat(WinRmErrorFormatter.format(ex))
                .contains("DOMINIO\\usuario")
                .contains("Remote Management Users");
    }

    @Test
    void returnsRawMessageOrClassNameForGenericErrors() {
        assertThat(WinRmErrorFormatter.format(new RuntimeException("Connection timed out")))
                .isEqualTo("Connection timed out");
        assertThat(WinRmErrorFormatter.format(new RuntimeException()))
                .isEqualTo("RuntimeException");
    }
}
