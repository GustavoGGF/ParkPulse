package com.parkpulse.integration.dns;

import io.cloudsoft.winrm4j.client.PayloadEncryptionMode;
import io.cloudsoft.winrm4j.client.ShellCommand;
import io.cloudsoft.winrm4j.client.WinRmClient;
import io.cloudsoft.winrm4j.client.WinRmClientBuilder;
import io.cloudsoft.winrm4j.client.WinRmClientContext;
import io.cloudsoft.winrm4j.client.encryption.AsyncHttpEncryptionAwareConduitFactory;
import java.io.IOException;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.transport.Conduit;
import org.apache.cxf.transport.http.asyncclient.AsyncHTTPConduit;
import org.apache.http.client.config.AuthSchemes;
import org.apache.http.config.Registry;
import org.apache.http.config.RegistryBuilder;
import org.apache.http.conn.ssl.NoopHostnameVerifier;
import org.apache.http.impl.conn.DefaultSchemePortResolver;
import org.apache.http.impl.conn.SystemDefaultDnsResolver;
import org.apache.http.impl.nio.client.HttpAsyncClientBuilder;
import org.apache.http.impl.nio.conn.ManagedNHttpClientConnectionFactory;
import org.apache.http.impl.nio.conn.PoolingNHttpClientConnectionManager;
import org.apache.http.impl.nio.reactor.DefaultConnectingIOReactor;
import org.apache.http.nio.conn.NoopIOSessionStrategy;
import org.apache.http.nio.conn.SchemeIOSessionStrategy;
import org.apache.http.nio.conn.ssl.SSLIOSessionStrategy;
import org.apache.http.nio.reactor.IOReactorException;

/**
 * {@link AsyncHttpEncryptionAwareConduitFactory} customizado que registra um {@link SSLIOSessionStrategy}
 * trust-all no {@link PoolingNHttpClientConnectionManager} e substitui o campo {@code factory} do
 * {@link AsyncHTTPConduit} após {@code WinRmClientBuilder.build()}, pois o {@code WinRmFactory}
 * sobrescreve {@code endpointConduitFactory} durante a criação do serviço.
 */
class TrustAllAsyncHttpConduitFactory extends AsyncHttpEncryptionAwareConduitFactory {

    private volatile PoolingNHttpClientConnectionManager trustAllConnManager;

    TrustAllAsyncHttpConduitFactory(Map<String, Object> busProperties) {
        super(PayloadEncryptionMode.OFF, Set.of(AuthSchemes.NTLM), busProperties);
    }

    @Override
    protected void adaptClientBuilder(HttpAsyncClientBuilder httpAsyncClientBuilder) {
        SSLIOSessionStrategy trustAllStrategy =
                new SSLIOSessionStrategy(createTrustAllSslContext(), NoopHostnameVerifier.INSTANCE);
        Registry<SchemeIOSessionStrategy> registry = RegistryBuilder.<SchemeIOSessionStrategy>create()
                .register("http", NoopIOSessionStrategy.INSTANCE)
                .register("https", trustAllStrategy)
                .build();
        try {
            DefaultConnectingIOReactor ioReactor = new DefaultConnectingIOReactor();
            PoolingNHttpClientConnectionManager manager = new PoolingNHttpClientConnectionManager(
                    ioReactor,
                    new ManagedNHttpClientConnectionFactory(),
                    registry,
                    DefaultSchemePortResolver.INSTANCE,
                    SystemDefaultDnsResolver.INSTANCE,
                    -1L,
                    TimeUnit.MILLISECONDS);
            this.trustAllConnManager = manager;
            httpAsyncClientBuilder
                    .setConnectionManager(manager)
                    .setSSLStrategy(trustAllStrategy);
        } catch (IOReactorException ex) {
            throw new IllegalStateException("Falha ao inicializar IOReactor trust-all para WinRM HTTPS.", ex);
        }
    }

    @Override
    public void shutdown() {
        PoolingNHttpClientConnectionManager manager = this.trustAllConnManager;
        if (manager != null) {
            this.trustAllConnManager = null;
            try {
                manager.shutdown();
            } catch (IOException ignored) {
                // Encerramento best-effort do pool HTTP assíncrono trust-all.
            }
        }
        super.shutdown();
    }

    /** Executa um script PowerShell via WinRM HTTPS usando este conduit trust-all. */
    static WinRmDnsManagerClient.WinRmCommandResult executePowerShell(
            DnsProperties settings,
            WinRmDnsManagerClient.ParsedUsername parsed,
            String password,
            String script) {
        WinRmClientContext context = WinRmClientContext.newInstance();
        TrustAllAsyncHttpConduitFactory conduitFactory = new TrustAllAsyncHttpConduitFactory(Map.of());
        try {
            String endpoint = "https://" + settings.server().trim() + ":" + settings.effectiveWinrmPort() + "/wsman";
            WinRmClientBuilder builder = WinRmClient.builder(endpoint)
                    .credentials(parsed.domain(), parsed.username(), password)
                    .authenticationScheme(AuthSchemes.NTLM)
                    .disableCertificateChecks(true)
                    .context(context);
            try (WinRmClient client = builder.build()) {
                attachConduitFactory(client, conduitFactory);
                return executeWithClient(client, script);
            }
        } finally {
            conduitFactory.shutdown();
            context.shutdown();
        }
    }

    static WinRmDnsManagerClient.WinRmCommandResult executeWithClient(WinRmClient client, String script) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        try (ShellCommand shell = client.createShell()) {
            int exitCode = shell.execute(encodePowerShellCommand(script), out, err);
            return new WinRmDnsManagerClient.WinRmCommandResult(exitCode, out.toString(), err.toString());
        }
    }

    private static void attachConduitFactory(
            WinRmClient winRmClient,
            TrustAllAsyncHttpConduitFactory conduitFactory) {
        try {
            Field serviceField = WinRmClient.class.getDeclaredField("service");
            serviceField.setAccessible(true);
            Object service = serviceField.get(winRmClient);
            Client cxfClient = ClientProxy.getClient(service);
            Conduit conduit = cxfClient.getConduit();
            Field factoryField = AsyncHTTPConduit.class.getDeclaredField("factory");
            factoryField.setAccessible(true);
            factoryField.set(conduit, conduitFactory);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Falha ao anexar conduit HTTP trust-all no WinRmClient.", ex);
        }
    }

    static String encodePowerShellCommand(String script) {
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        return "powershell -NonInteractive -NoProfile -EncodedCommand " + encoded;
    }

    static SSLContext createTrustAllSslContext() {
        TrustManager[] trustAll = new TrustManager[] {
            new X509TrustManager() {
                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }

                @Override
                public void checkClientTrusted(X509Certificate[] certs, String authType) {
                    // Aceita qualquer certificado quando trust-all está explicitamente habilitado.
                }

                @Override
                public void checkServerTrusted(X509Certificate[] certs, String authType) {
                    // Aceita qualquer certificado quando trust-all está explicitamente habilitado.
                }
            }
        };
        try {
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustAll, new SecureRandom());
            return sslContext;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Falha ao inicializar SSLContext trust-all para WinRM HTTPS.", ex);
        }
    }
}
