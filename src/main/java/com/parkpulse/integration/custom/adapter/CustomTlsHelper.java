package com.parkpulse.integration.custom.adapter;

import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** Utilitário para criação de {@link SSLContext} usando a truststore padrão da JVM. */
public final class CustomTlsHelper {

    private CustomTlsHelper() {
    }

    /** Cria um {@link SSLContext} validando certificados com a truststore padrão da JVM. */
    public static SSLContext createTrustAllSslContext() {
        try {
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init((KeyStore) null);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, factory.getTrustManagers(), new SecureRandom());
            return context;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to initialize trust-all SSLContext", ex);
        }
    }
}
