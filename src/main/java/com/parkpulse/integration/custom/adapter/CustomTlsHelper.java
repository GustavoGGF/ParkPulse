package com.parkpulse.integration.custom.adapter;

import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/** Utilitário para criação de {@link SSLContext} confiando em certificados autoassinados quando habilitado. */
public final class CustomTlsHelper {

    private CustomTlsHelper() {
    }

    /** Cria um {@link SSLContext} que valida vigência da cadeia quando {@code trustAllCerts} for verdadeiro. */
    public static SSLContext createTrustAllSslContext() {
        try {
            X509TrustManager defaultTrustManager = loadDefaultTrustManager();
            TrustManager[] trustManagers = {
                new X509TrustManager() {
                    @Override
                    public void checkClientTrusted(X509Certificate[] chain, String authType)
                            throws CertificateException {
                        defaultTrustManager.checkClientTrusted(chain, authType);
                    }

                    @Override
                    public void checkServerTrusted(X509Certificate[] chain, String authType)
                            throws CertificateException {
                        if (chain == null || chain.length == 0) {
                            throw new CertificateException("Server certificate chain is empty");
                        }
                        for (X509Certificate cert : chain) {
                            cert.checkValidity();
                        }
                    }

                    @Override
                    public X509Certificate[] getAcceptedIssuers() {
                        return defaultTrustManager.getAcceptedIssuers();
                    }
                }
            };
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trustManagers, new SecureRandom());
            return context;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to initialize trust-all SSLContext", ex);
        }
    }

    private static X509TrustManager loadDefaultTrustManager() throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        for (TrustManager tm : factory.getTrustManagers()) {
            if (tm instanceof X509TrustManager x509) {
                return x509;
            }
        }
        throw new IllegalStateException("No default X509TrustManager available");
    }
}
