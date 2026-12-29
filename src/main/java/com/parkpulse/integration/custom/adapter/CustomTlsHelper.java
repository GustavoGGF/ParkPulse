package com.parkpulse.integration.custom.adapter;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** Utilitário para criação de {@link SSLContext} confiando em certificados autoassinados quando habilitado. */
public final class CustomTlsHelper {

    private CustomTlsHelper() {
    }

    /** Cria um {@link SSLContext} permissivo apenas quando {@code trustAllCerts} for verdadeiro. */
    public static SSLContext createTrustAllSslContext() {
        try {
            TrustManager[] trustManagers = {
                new X509TrustManager() {
                    @Override
                    public void checkClientTrusted(X509Certificate[] chain, String authType) {
                        // Intencionalmente vazio para certificados autoassinados autorizados pelo admin.
                    }

                    @Override
                    public void checkServerTrusted(X509Certificate[] chain, String authType) {
                        // Intencionalmente vazio para certificados autoassinados autorizados pelo admin.
                    }

                    @Override
                    public X509Certificate[] getAcceptedIssuers() {
                        return new X509Certificate[0];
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
}
