package com.parkpulse.integration.dns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WinRmSoapClientTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void executesCreateCommandMultiChunkReceiveAndDelete() throws Exception {
        List<String> actions = new ArrayList<>();
        AtomicInteger receiveCount = new AtomicInteger();
        String part1 = Base64.getEncoder().encodeToString("hello ".getBytes(StandardCharsets.UTF_8));
        String part2 = Base64.getEncoder().encodeToString("world".getBytes(StandardCharsets.UTF_8));
        String err = Base64.getEncoder().encodeToString("warn".getBytes(StandardCharsets.UTF_8));

        String endpoint = startServer((requestBody) -> {
            if (requestBody.contains("/transfer/Create")) {
                actions.add("Create");
                return soapResponse("<rsp:Shell xmlns:rsp=\"http://schemas.microsoft.com/wbem/wsman/1/windows/shell\">"
                        + "<rsp:ShellId>shell-123</rsp:ShellId></rsp:Shell>");
            }
            if (requestBody.contains("/windows/shell/Command")) {
                actions.add("Command");
                return soapResponse(
                        "<rsp:CommandResponse xmlns:rsp=\"http://schemas.microsoft.com/wbem/wsman/1/windows/shell\">"
                                + "<rsp:CommandId>cmd-456</rsp:CommandId></rsp:CommandResponse>");
            }
            if (requestBody.contains("/windows/shell/Receive")) {
                actions.add("Receive");
                if (receiveCount.incrementAndGet() == 1) {
                    return soapResponse(
                            "<rsp:ReceiveResponse xmlns:rsp=\"http://schemas.microsoft.com/wbem/wsman/1/windows/shell\">"
                                    + "<rsp:Stream Name=\"stdout\">" + part1 + "</rsp:Stream>"
                                    + "<rsp:CommandState State=\"http://schemas.microsoft.com/wbem/wsman/1/windows/shell/CommandState/Running\"/>"
                                    + "</rsp:ReceiveResponse>");
                }
                return soapResponse(
                        "<rsp:ReceiveResponse xmlns:rsp=\"http://schemas.microsoft.com/wbem/wsman/1/windows/shell\">"
                                + "<rsp:Stream Name=\"stdout\">" + part2 + "</rsp:Stream>"
                                + "<rsp:Stream Name=\"stderr\">" + err + "</rsp:Stream>"
                                + "<rsp:CommandState State=\"http://schemas.microsoft.com/wbem/wsman/1/windows/shell/CommandState/Done\">"
                                + "<rsp:ExitCode>0</rsp:ExitCode></rsp:CommandState>"
                                + "</rsp:ReceiveResponse>");
            }
            if (requestBody.contains("/transfer/Delete")) {
                actions.add("Delete");
                return soapResponse("");
            }
            return soapResponse("");
        }, 200);

        DnsProperties props = new DnsProperties(
                true, "127.0.0.1", 53, "corp.local", null, 3000,
                true, server.getAddress().getPort(), false, "CORP\\svc", "secret", false);
        WinRmDnsManagerClient.WinRmCommandResult result = WinRmSoapClient.executePowerShell(
                endpoint, props, new WinRmDnsManagerClient.ParsedUsername("CORP", "svc"), "secret", "Write-Output ok");

        assertThat(result.statusCode()).isZero();
        assertThat(result.stdOut()).isEqualTo("hello world");
        assertThat(result.stdErr()).isEqualTo("warn");
        assertThat(actions).containsExactly("Create", "Command", "Receive", "Receive", "Delete");
    }

    @Test
    void throwsOnHttpErrorAndSoapFaultAndStillDeletesShell() throws Exception {
        String httpErrorEndpoint = startServer(body -> "Unauthorized", 401);
        DnsProperties props = new DnsProperties(
                true, "127.0.0.1", 53, "corp.local", null, 3000,
                true, server.getAddress().getPort(), false, "svc", "secret", false);
        WinRmDnsManagerClient.ParsedUsername parsed = new WinRmDnsManagerClient.ParsedUsername(null, "svc");

        assertThatThrownBy(() -> WinRmSoapClient.executePowerShell(
                        httpErrorEndpoint, props, parsed, "secret", "Get-Date"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HTTP 401");
        server.stop(0);

        List<String> actions = new ArrayList<>();
        String faultEndpoint = startServer(body -> {
            if (body.contains("/transfer/Create")) {
                actions.add("Create");
                return soapResponse("<rsp:Shell xmlns:rsp=\"http://schemas.microsoft.com/wbem/wsman/1/windows/shell\">"
                        + "<rsp:ShellId>shell-1</rsp:ShellId></rsp:Shell>");
            }
            if (body.contains("/windows/shell/Command")) {
                actions.add("Command");
                return soapResponse("<s:Fault><s:Reason><s:Text>Access denied</s:Text></s:Reason></s:Fault>");
            }
            if (body.contains("/transfer/Delete")) {
                actions.add("Delete");
                return soapResponse("");
            }
            return soapResponse("");
        }, 200);

        assertThatThrownBy(() -> WinRmSoapClient.executePowerShell(
                        faultEndpoint, props, parsed, "secret", "Get-Date"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Access denied");
        assertThat(actions).containsExactly("Create", "Command", "Delete");
    }

    @Test
    void createsTrustAllSslContextAndBuildsEndpoints() {
        DnsProperties httpsProps = new DnsProperties(
                true, "dc01.corp.local", 53, "corp.local", null, 3000,
                true, 5986, true, "CORP\\svc", "secret", true);
        DnsProperties httpProps = new DnsProperties(
                true, "dc01.corp.local", 53, "corp.local", null, 3000,
                true, 5985, false, "CORP\\svc", "secret", false);

        assertThat(WinRmSoapClient.buildEndpoint(httpsProps)).isEqualTo("https://dc01.corp.local:5986/wsman");
        assertThat(WinRmSoapClient.buildEndpoint(httpProps)).isEqualTo("http://dc01.corp.local:5985/wsman");
        assertThat(WinRmSoapClient.createTrustAllSslContext().getProtocol()).isEqualTo("TLS");
        assertThat(WinRmSoapClient.encodePowerShellCommand("Get-Date"))
                .startsWith("powershell -NonInteractive -NoProfile -EncodedCommand ");

        DnsProperties metadataHost = new DnsProperties(
                true, "169.254.169.254", 53, "corp.local", null, 3000,
                true, 5985, false, "svc", "secret", false);
        DnsProperties injectedHost = new DnsProperties(
                true, "evil.local/path", 53, "corp.local", null, 3000,
                true, 5985, false, "svc", "secret", false);
        DnsProperties invalidPort = new DnsProperties(
                true, "dc01.corp.local", 53, "corp.local", null, 3000,
                true, 70000, false, "svc", "secret", false);
        assertThatThrownBy(() -> WinRmSoapClient.buildEndpoint(metadataHost))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WinRmSoapClient.buildEndpoint(injectedHost))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WinRmSoapClient.buildEndpoint(invalidPort))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WinRmSoapClient.validateEndpoint("ftp://dc01.corp.local/wsman"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WinRmSoapClient.validateEndpoint("http://user:pass@dc01.corp.local/wsman"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WinRmSoapClient.validateEndpoint("http://dc01.corp.local:5985/other"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void respondsToNtlmChallengeWithAuthorizationHeader() throws Exception {
        List<String> authHeaders = new ArrayList<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/wsman", exchange -> {
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            authHeaders.add(auth != null ? auth : "");
            exchange.getRequestBody().readAllBytes();
            if (auth == null) {
                exchange.getResponseHeaders().add("WWW-Authenticate", "NTLM");
                exchange.sendResponseHeaders(401, -1);
            } else {
                byte[] responseBytes = soapResponse(
                        "<s:Fault><s:Reason><s:Text>NTLM received</s:Text></s:Reason></s:Fault>")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/soap+xml; charset=utf-8");
                exchange.sendResponseHeaders(200, responseBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(responseBytes);
                }
            }
        });
        server.start();
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/wsman";
        DnsProperties props = new DnsProperties(
                true, "127.0.0.1", 53, "corp.local", null, 3000,
                true, server.getAddress().getPort(), false, "CORP\\svc", "secret", false);

        assertThatThrownBy(() -> WinRmSoapClient.executePowerShell(
                        endpoint, props, new WinRmDnsManagerClient.ParsedUsername("CORP", "svc"), "secret", "Get-Date"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("NTLM received");
        assertThat(authHeaders).hasSize(2);
        assertThat(authHeaders.get(0)).isEmpty();
        assertThat(authHeaders.get(1)).startsWith("NTLM ");
    }

    @Test
    void validatesHostAndEndpointAgainstDisallowedTargets() {
        assertThat(WinRmSoapClient.validateHost("dc01.corp.local")).isEqualTo("dc01.corp.local");
        assertThatThrownBy(() -> WinRmSoapClient.validateHost("169.254.169.254"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> WinRmSoapClient.validateHost("[fe80::1]"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> WinRmSoapClient.validateHost("0.0.0.0"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> WinRmSoapClient.validateHost("[::]"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> WinRmSoapClient.validateHost("224.0.0.1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> WinRmSoapClient.validateEndpoint("http://127.0.0.1:5985/wsman#frag"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("fragment");
    }

    private String startServer(java.util.function.Function<String, String> handler, int status) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/wsman", exchange -> {
            String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] responseBytes = handler.apply(requestBody).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/soap+xml; charset=utf-8");
            exchange.sendResponseHeaders(status, responseBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBytes);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/wsman";
    }

    private static String soapResponse(String body) {
        return "<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\"><s:Body>"
                + body
                + "</s:Body></s:Envelope>";
    }
}
