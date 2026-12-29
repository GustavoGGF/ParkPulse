package com.parkpulse.integration.dns;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.service.AdConnectorConfigService;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import io.cloudsoft.winrm4j.client.WinRmClientContext;
import io.cloudsoft.winrm4j.winrm.WinRmTool;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.xml.bind.DatatypeConverter;
import javax.xml.soap.MessageFactory;
import javax.xml.soap.SOAPConstants;
import org.apache.http.client.config.AuthSchemes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WinRmDnsManagerClientTest {

    private final AdConnectorConfigService adConfigService = mock(AdConnectorConfigService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static DnsProperties winrmProps(String user, String pass) {
        return new DnsProperties(
                true, "10.1.1.18", 53, "corp.local", null, 3000,
                true, 5986, true, user, pass, true);
    }

    private WinRmDnsManagerClient stubClient(WinRmDnsManagerClient.WinRmCommandResult result) {
        return new WinRmDnsManagerClient(adConfigService, objectMapper) {
            @Override
            protected WinRmCommandResult executePowerShell(
                    DnsProperties settings, String username, String password, String script) {
                return result;
            }
        };
    }

    @Test
    void parsesJsonArrayFromZoneQueryAndGroupsByShortHostname() {
        String json = "["
                + "{\"HostName\":\"WS-01\",\"Ip\":\"10.1.1.50\",\"Timestamp\":\"2026-12-08T13:51:00Z\"},"
                + "{\"HostName\":\"ws-01.corp.local.\",\"Ip\":\"10.1.1.51\",\"Timestamp\":null},"
                + "{\"HostName\":\"@\",\"Ip\":\"10.1.1.18\",\"Timestamp\":null}"
                + "]";
        WinRmDnsManagerClient client = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(0, json, ""));

        Map<String, List<DnsManagerRecord>> map = client.fetchZoneARecords(winrmProps("admin", "secret"));

        assertThat(map).containsOnlyKeys("ws-01");
        assertThat(map.get("ws-01")).hasSize(2);
        assertThat(map.get("ws-01").get(0).ipv4Address()).isEqualTo("10.1.1.50");
        assertThat(map.get("ws-01").get(0).timestamp()).isEqualTo(Instant.parse("2026-12-08T13:51:00Z"));
        assertThat(map.get("ws-01").get(1).timestamp()).isNull();
    }

    @Test
    void parsesSingleJsonObjectFromHostQuery() {
        String json = "{\"HostName\":\"WS-02\",\"Ip\":\"10.1.1.52\",\"Timestamp\":\"2026-12-10T09:00:00Z\"}";
        WinRmDnsManagerClient client = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(0, json, ""));

        List<DnsManagerRecord> records = client.fetchHostARecords("WS-02.corp.local", winrmProps("admin", "secret"));

        assertThat(records).hasSize(1);
        assertThat(records.getFirst().ipv4Address()).isEqualTo("10.1.1.52");
        assertThat(records.getFirst().timestamp()).isEqualTo(Instant.parse("2026-12-10T09:00:00Z"));
    }

    @Test
    void returnsEmptyListWhenPowerShellOutputIsBlank() {
        WinRmDnsManagerClient client = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(0, "   ", ""));

        assertThat(client.fetchZoneARecords(winrmProps("admin", "secret"))).isEmpty();
    }

    @Test
    void fallsBackToAdCredentialsWhenWinrmCredentialsAreBlank() {
        AdConnectionSettings adSettings = new AdConnectionSettings(
                "ldap://10.1.1.18:389", "DC=corp,DC=local", "CORP\\svc_parkpulse", "ad-secret",
                "(objectClass=computer)", 5000, 10000, 500);
        when(adConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(adSettings));

        WinRmDnsManagerClient client = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(0, "corp.local", ""));
        DnsConnectionTestResult result = client.testConnection(winrmProps("", ""));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).contains("HTTPS").contains("5986").contains("corp.local");
    }

    @Test
    void testConnectionFailsGracefullyWhenMissingZoneOrCredentials() {
        when(adConfigService.resolveRuntimeSettings()).thenReturn(Optional.empty());
        WinRmDnsManagerClient client = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(0, "", ""));

        assertThat(client.testConnection(null).success()).isFalse();
        assertThat(client.testConnection(new DnsProperties(
                true, "10.1.1.18", 53, null, null, 3000, true, 5986, true, "u", "p", true)).success()).isFalse();
        assertThat(client.testConnection(winrmProps("", "")).success()).isFalse();
    }

    @Test
    void throwsOnInvalidZoneInvalidHostnameAndNonZeroExitCode() {
        WinRmDnsManagerClient failing = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(1, "", "Access denied"));
        DnsProperties badZone = new DnsProperties(
                true, "10.1.1.18", 53, "corp;whoami", null, 3000, true, 5986, true, "u", "p", true);

        assertThatThrownBy(() -> failing.fetchZoneARecords(badZone))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class);
        assertThatThrownBy(() -> failing.fetchHostARecords("bad;host", winrmProps("u", "p")))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class);
        assertThatThrownBy(() -> failing.fetchZoneARecords(winrmProps("u", "p")))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class)
                .hasMessageContaining("Access denied");
        assertThatThrownBy(() -> failing.fetchHostARecords("WS-01", winrmProps("u", "p")))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class);
    }

    @Test
    void buildsAndExecutesRemoveHostARecordScriptAndValidatesInputs() {
        String script = WinRmDnsManagerClient.buildRemoveHostARecordScript("corp.local", "ws-01", "10.1.1.50");
        assertThat(script).isEqualTo(
                "Remove-DnsServerResourceRecord -ZoneName 'corp.local' -Name 'ws-01' -RRType A -RecordData '10.1.1.50' -Force");

        WinRmDnsManagerClient ok = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(0, "", ""));
        ok.removeHostARecord("WS-01.corp.local", "10.1.1.50", winrmProps("admin", "secret"));

        assertThatThrownBy(() -> ok.removeHostARecord("bad;host", "10.1.1.50", winrmProps("admin", "secret")))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class)
                .hasMessageContaining("Hostname inválido");
        assertThatThrownBy(() -> ok.removeHostARecord("WS-01", "10.1.1.50;whoami", winrmProps("admin", "secret")))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class)
                .hasMessageContaining("Endereço IPv4 inválido");

        when(adConfigService.resolveRuntimeSettings()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> ok.removeHostARecord("WS-01", "10.1.1.50", winrmProps("", "")))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class)
                .hasMessageContaining("Credenciais WinRM não configuradas");

        WinRmDnsManagerClient failing = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(1, "", "Record not found"));
        assertThatThrownBy(() -> failing.removeHostARecord("WS-01", "10.1.1.50", winrmProps("admin", "secret")))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class)
                .hasMessageContaining("Record not found");
    }

    @Test
    void throwsOnMalformedJson() {
        WinRmDnsManagerClient client = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(0, "{invalid", ""));
        assertThatThrownBy(() -> client.fetchZoneARecords(winrmProps("u", "p")))
                .isInstanceOf(WinRmDnsManagerClient.DnsManagerException.class)
                .hasMessageContaining("JSON");
    }

    @Test
    void testConnectionReportsErrorWhenCommandFails() {
        WinRmDnsManagerClient failing = stubClient(new WinRmDnsManagerClient.WinRmCommandResult(1, "", "Zone not found"));
        DnsConnectionTestResult result = failing.testConnection(winrmProps("u", "p"));
        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("Zone not found");
    }

    @Test
    void initializesWinRmContextAndJaxbClassesOnJava21() throws Exception {
        String encoded = DatatypeConverter.printBase64Binary("test".getBytes(StandardCharsets.UTF_16LE));
        assertThat(encoded).isNotBlank();
        assertThat(MessageFactory.newInstance()).isNotNull();
        assertThat(MessageFactory.newInstance(SOAPConstants.SOAP_1_2_PROTOCOL)).isNotNull();

        WinRmClientContext context = WinRmClientContext.newInstance();
        try {
            WinRmTool tool = WinRmTool.Builder.builder("127.0.0.1", "user", "pass")
                    .port(5986)
                    .useHttps(true)
                    .disableCertificateChecks(true)
                    .authenticationScheme(AuthSchemes.NTLM)
                    .context(context)
                    .build();
            assertThat(tool).isNotNull();
        } finally {
            context.shutdown();
        }
    }

    @Test
    void createToolBuilderUsesDisableCertificateChecksWithoutOverridingTlsParameters() throws Exception {
        WinRmDnsManagerClient client = new WinRmDnsManagerClient(adConfigService, objectMapper);
        WinRmDnsManagerClient.ParsedUsername parsed = new WinRmDnsManagerClient.ParsedUsername("CORP", "svc");

        WinRmClientContext context = WinRmClientContext.newInstance();
        try {
            DnsProperties trustAllProps = new DnsProperties(
                    true, "10.1.1.18", 53, "corp.local", null, 3000,
                    true, 5986, true, "CORP\\svc", "secret", true);
            WinRmTool.Builder trustAllBuilder = client.createToolBuilder(trustAllProps, parsed, "secret", context);
            assertThat(readField(trustAllBuilder, "disableCertificateChecks")).isEqualTo(true);
            assertThat(readField(trustAllBuilder, "sslContext")).isNull();
            assertThat(readField(trustAllBuilder, "hostnameVerifier")).isNull();

            DnsProperties strictProps = new DnsProperties(
                    true, "10.1.1.18", 53, "corp.local", null, 3000,
                    true, 5986, true, "CORP\\svc", "secret", false);
            WinRmTool.Builder strictBuilder = client.createToolBuilder(strictProps, parsed, "secret", context);
            assertThat(readField(strictBuilder, "disableCertificateChecks")).isEqualTo(false);
            assertThat(readField(strictBuilder, "sslContext")).isNull();
            assertThat(readField(strictBuilder, "hostnameVerifier")).isNull();
        } finally {
            context.shutdown();
        }
    }

    private static Object readField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    @Test
    void trustAllCertsAcceptsSelfSignedHttpsServerWhileStrictRejectsIt(@TempDir Path tempDir) throws Exception {
        Path keystorePath = tempDir.resolve("selfsigned.p12");
        char[] storePass = "changeit".toCharArray();
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        Process proc = new ProcessBuilder(
                keytool, "-genkeypair",
                "-alias", "test",
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "1",
                "-storetype", "PKCS12",
                "-keystore", keystorePath.toString(),
                "-storepass", "changeit",
                "-keypass", "changeit",
                "-dname", "CN=localhost")
                .redirectErrorStream(true)
                .start();
        assertThat(proc.waitFor()).isZero();

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keystorePath)) {
            ks.load(in, storePass);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, storePass);
        SSLContext serverSsl = SSLContext.getInstance("TLS");
        serverSsl.init(kmf.getKeyManagers(), null, null);

        HttpsServer server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(serverSsl));
        server.createContext("/wsman", exchange -> {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            WinRmDnsManagerClient client = new WinRmDnsManagerClient(adConfigService, objectMapper);

            DnsProperties strictProps = new DnsProperties(
                    true, "127.0.0.1", 53, "corp.local", null, 3000,
                    true, port, true, "CORP\\svc", "secret", false);
            DnsConnectionTestResult strictResult = client.testConnection(strictProps);
            assertThat(strictResult.success()).isFalse();
            assertThat(strictResult.message()).contains("Certificado HTTPS do servidor não é confiável");

            DnsProperties trustAllProps = new DnsProperties(
                    true, "127.0.0.1", 53, "corp.local", null, 3000,
                    true, port, true, "CORP\\svc", "secret", true);
            DnsConnectionTestResult trustAllResult = client.testConnection(trustAllProps);
            assertThat(trustAllResult.success()).isFalse();
            assertThat(trustAllResult.message())
                    .doesNotContain("Certificado HTTPS do servidor não é confiável")
                    .doesNotContain("PKIX");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void testConnectionIncludesRootCauseMessageWhenWinRmThrows() {
        WinRmDnsManagerClient throwing = new WinRmDnsManagerClient(adConfigService, objectMapper) {
            @Override
            protected WinRmCommandResult executePowerShell(
                    DnsProperties settings, String username, String password, String script) {
                throw new RuntimeException("failed task", new IllegalStateException("PKIX path building failed"));
            }
        };

        DnsConnectionTestResult result = throwing.testConnection(winrmProps("u", "p"));
        assertThat(result.success()).isFalse();
        assertThat(result.message())
                .contains("failed task")
                .contains("PKIX path building failed");
    }

    @Test
    void extractsRootCauseMessageForSingleAndNestedExceptions() {
        assertThat(WinRmDnsManagerClient.rootCauseMessage(new RuntimeException("direct error")))
                .isEqualTo("direct error");
        assertThat(WinRmDnsManagerClient.rootCauseMessage(
                new RuntimeException("outer", new IllegalStateException("inner"))))
                .isEqualTo("inner");
        assertThat(WinRmDnsManagerClient.rootCauseMessage(new RuntimeException()))
                .isEqualTo("RuntimeException");
    }

    @Test
    void parsesDomainAndUsernameForNtlmFormats() {
        WinRmDnsManagerClient.ParsedUsername backslash =
                WinRmDnsManagerClient.parseDomainAndUsername("NT-LUPATECH\\gfreitas");
        assertThat(backslash.domain()).isEqualTo("NT-LUPATECH");
        assertThat(backslash.username()).isEqualTo("gfreitas");

        WinRmDnsManagerClient.ParsedUsername upn =
                WinRmDnsManagerClient.parseDomainAndUsername("gfreitas@nt-lupatech.com.br");
        assertThat(upn.domain()).isEqualTo("nt-lupatech.com.br");
        assertThat(upn.username()).isEqualTo("gfreitas");

        WinRmDnsManagerClient.ParsedUsername plain =
                WinRmDnsManagerClient.parseDomainAndUsername("gfreitas");
        assertThat(plain.domain()).isNull();
        assertThat(plain.username()).isEqualTo("gfreitas");

        assertThat(WinRmDnsManagerClient.parseDomainAndUsername(null))
                .isEqualTo(new WinRmDnsManagerClient.ParsedUsername(null, ""));
        assertThat(WinRmDnsManagerClient.parseDomainAndUsername("   "))
                .isEqualTo(new WinRmDnsManagerClient.ParsedUsername(null, ""));
        assertThat(WinRmDnsManagerClient.parseDomainAndUsername("\\user").domain()).isNull();
        assertThat(WinRmDnsManagerClient.parseDomainAndUsername("domain\\").domain()).isNull();
        assertThat(WinRmDnsManagerClient.parseDomainAndUsername("@domain").domain()).isNull();
        assertThat(WinRmDnsManagerClient.parseDomainAndUsername("user@").domain()).isNull();

        WinRmClientContext context = WinRmClientContext.newInstance();
        try {
            WinRmTool tool = WinRmTool.Builder.builder(
                            "SDC01.nt-lupatech.com.br", backslash.domain(), backslash.username(), "secret")
                    .port(5986)
                    .useHttps(true)
                    .authenticationScheme(AuthSchemes.NTLM)
                    .context(context)
                    .build();
            assertThat(tool).isNotNull();
        } finally {
            context.shutdown();
        }
    }
}
