package com.parkpulse.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;

/**
 * Formulário de configuração de SSL/TLS (HTTPS) exibido em {@code /settings/tls}.
 */
public class TlsConfigForm {

    private boolean enabled;
    private boolean redirectHttp;

    @Min(value = 1, message = "A porta HTTPS deve ser maior ou igual a 1.")
    @Max(value = 65535, message = "A porta HTTPS deve ser menor ou igual a 65535.")
    private int httpsPublicPort = 8443;

    private String certificatePem;
    private String privateKeyPem;

    private boolean hasCertificate;
    private boolean hasPrivateKey;
    private String subjectCn;
    private String issuerCn;
    private Instant notBefore;
    private Instant notAfter;
    private boolean expired;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isRedirectHttp() {
        return redirectHttp;
    }

    public void setRedirectHttp(boolean redirectHttp) {
        this.redirectHttp = redirectHttp;
    }

    public int getHttpsPublicPort() {
        return httpsPublicPort;
    }

    public void setHttpsPublicPort(int httpsPublicPort) {
        this.httpsPublicPort = httpsPublicPort;
    }

    public String getCertificatePem() {
        return certificatePem;
    }

    public void setCertificatePem(String certificatePem) {
        this.certificatePem = certificatePem;
    }

    public String getPrivateKeyPem() {
        return privateKeyPem;
    }

    public void setPrivateKeyPem(String privateKeyPem) {
        this.privateKeyPem = privateKeyPem;
    }

    public boolean isHasCertificate() {
        return hasCertificate;
    }

    public void setHasCertificate(boolean hasCertificate) {
        this.hasCertificate = hasCertificate;
    }

    public boolean isHasPrivateKey() {
        return hasPrivateKey;
    }

    public void setHasPrivateKey(boolean hasPrivateKey) {
        this.hasPrivateKey = hasPrivateKey;
    }

    public String getSubjectCn() {
        return subjectCn;
    }

    public void setSubjectCn(String subjectCn) {
        this.subjectCn = subjectCn;
    }

    public String getIssuerCn() {
        return issuerCn;
    }

    public void setIssuerCn(String issuerCn) {
        this.issuerCn = issuerCn;
    }

    public Instant getNotBefore() {
        return notBefore;
    }

    public void setNotBefore(Instant notBefore) {
        this.notBefore = notBefore;
    }

    public Instant getNotAfter() {
        return notAfter;
    }

    public void setNotAfter(Instant notAfter) {
        this.notAfter = notAfter;
    }

    public boolean isExpired() {
        return expired;
    }

    public void setExpired(boolean expired) {
        this.expired = expired;
    }
}
