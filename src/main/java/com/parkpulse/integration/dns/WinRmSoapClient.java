package com.parkpulse.integration.dns;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.apache.hc.client5.http.auth.AuthSchemeFactory;
import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.NTCredentials;
import org.apache.hc.client5.http.auth.StandardAuthScheme;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider;
import org.apache.hc.client5.http.impl.auth.NTLMSchemeFactory;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.config.RegistryBuilder;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Cliente WS-Management (WinRM) nativo baseado em Apache HttpClient 5 para execução de comandos
 * PowerShell remotos sem depender de {@code winrm4j}, CXF ou JAXB 2.x.
 */
final class WinRmSoapClient {

    private static final ContentType SOAP_CONTENT_TYPE =
            ContentType.create("application/soap+xml", StandardCharsets.UTF_8);
    private static final String ACTION_CREATE = "http://schemas.xmlsoap.org/ws/2004/09/transfer/Create";
    private static final String ACTION_COMMAND =
            "http://schemas.microsoft.com/wbem/wsman/1/windows/shell/Command";
    private static final String ACTION_RECEIVE =
            "http://schemas.microsoft.com/wbem/wsman/1/windows/shell/Receive";
    private static final String ACTION_DELETE = "http://schemas.xmlsoap.org/ws/2004/09/transfer/Delete";
    private static final String RESOURCE_URI =
            "http://schemas.microsoft.com/wbem/wsman/1/windows/shell/cmd";
    private static final String NS_SOAP = "http://www.w3.org/2003/05/soap-envelope";
    private static final String NS_WSMAN = "http://schemas.dmtf.org/wbem/wsman/1/wsman.xsd";
    private static final String NS_SHELL = "http://schemas.microsoft.com/wbem/wsman/1/windows/shell";
    private static final String WSMAN_PATH = "/wsman";
    private static final int MAX_RECEIVE_ITERATIONS = 500;
    private static final Pattern SAFE_HOST_PATTERN =
            Pattern.compile("^[a-zA-Z0-9.-]+$|^\\[[0-9a-fA-F:]+\\]$");

    private WinRmSoapClient() {
    }

    /** Executa um script PowerShell via WinRM (HTTP ou HTTPS) com autenticação NTLM. */
    static WinRmDnsManagerClient.WinRmCommandResult executePowerShell(
            DnsProperties settings,
            WinRmDnsManagerClient.ParsedUsername parsed,
            String password,
            String script) {
        String endpoint = buildEndpoint(settings);
        return executePowerShell(endpoint, settings, parsed, password, script);
    }

    /** Sobrecarga usada em testes para apontar para um endpoint HTTP embarcado. */
    static WinRmDnsManagerClient.WinRmCommandResult executePowerShell(
            String endpoint,
            DnsProperties settings,
            WinRmDnsManagerClient.ParsedUsername parsed,
            String password,
            String script) {
        String encodedCommand = encodePowerShellCommand(script);
        try (CloseableHttpClient client = createHttpClient(settings, parsed, password)) {
            String shellId = createShell(client, endpoint);
            try {
                String commandId = executeCommand(client, endpoint, shellId, encodedCommand);
                return receiveOutput(client, endpoint, shellId, commandId);
            } finally {
                deleteShellQuietly(client, endpoint, shellId);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Falha de I/O na comunicação WinRM com " + endpoint, ex);
        }
    }

    static String encodePowerShellCommand(String script) {
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        return "powershell -NonInteractive -NoProfile -EncodedCommand " + encoded;
    }

    static String buildEndpoint(DnsProperties settings) {
        String scheme = settings.winrmUseHttps() ? "https" : "http";
        String host = validateHost(settings.server());
        int port = settings.effectiveWinrmPort();
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("WinRM port is invalid: " + port);
        }
        try {
            return new URI(scheme, null, host, port, WSMAN_PATH, null, null).toASCIIString();
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("Invalid WinRM endpoint host or port", ex);
        }
    }

    static URI validateEndpoint(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalArgumentException("WinRM endpoint must not be blank");
        }
        URI uri = URI.create(endpoint.trim());
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("WinRM endpoint must use http or https");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("WinRM endpoint must not contain user info");
        }
        if (!WSMAN_PATH.equals(uri.getRawPath())) {
            throw new IllegalArgumentException("WinRM endpoint path must be /wsman");
        }
        validateHost(uri.getHost());
        return uri;
    }

    private static String validateHost(String rawHost) {
        if (rawHost == null || rawHost.isBlank()) {
            throw new IllegalArgumentException("WinRM server host must not be blank");
        }
        String host = rawHost.trim().toLowerCase(Locale.ROOT);
        String unwrapped = host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1)
                : host;
        if (!SAFE_HOST_PATTERN.matcher(host).matches()
                || "169.254.169.254".equals(unwrapped)
                || unwrapped.startsWith("169.254.")
                || "0.0.0.0".equals(unwrapped)
                || "::".equals(unwrapped)
                || unwrapped.startsWith("fe80:")) {
            throw new IllegalArgumentException("WinRM server host is not allowed: " + rawHost);
        }
        return host;
    }

    static SSLContext createTrustAllSslContext() {
        try {
            X509TrustManager defaultTrustManager = loadDefaultTrustManager();
            TrustManager[] trustManagers = new TrustManager[] {
                new X509TrustManager() {
                    @Override
                    public X509Certificate[] getAcceptedIssuers() {
                        return defaultTrustManager.getAcceptedIssuers();
                    }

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
                }
            };
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustManagers, new SecureRandom());
            return sslContext;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Falha ao inicializar SSLContext para WinRM HTTPS.", ex);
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

    private static CloseableHttpClient createHttpClient(
            DnsProperties settings,
            WinRmDnsManagerClient.ParsedUsername parsed,
            String password) {
        BasicCredentialsProvider credentialsProvider = new BasicCredentialsProvider();
        credentialsProvider.setCredentials(
                new AuthScope(null, -1),
                new NTCredentials(
                        parsed.username(),
                        password != null ? password.toCharArray() : new char[0],
                        null,
                        parsed.domain()));

        PoolingHttpClientConnectionManagerBuilder cmBuilder = PoolingHttpClientConnectionManagerBuilder.create();
        if (settings.winrmUseHttps() && settings.winrmTrustAllCerts()) {
            cmBuilder.setTlsSocketStrategy(
                    new DefaultClientTlsStrategy(createTrustAllSslContext(), NoopHostnameVerifier.INSTANCE));
        }
        PoolingHttpClientConnectionManager connManager = cmBuilder.build();

        Timeout timeout = Timeout.ofMilliseconds(Math.max(settings.timeoutMs(), 1_000));
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(timeout)
                .setResponseTimeout(timeout)
                .setTargetPreferredAuthSchemes(List.of(StandardAuthScheme.NTLM))
                .build();

        return HttpClients.custom()
                .setConnectionManager(connManager)
                .setDefaultAuthSchemeRegistry(RegistryBuilder.<AuthSchemeFactory>create()
                        .register(StandardAuthScheme.NTLM, NTLMSchemeFactory.INSTANCE)
                        .build())
                .setDefaultCredentialsProvider(credentialsProvider)
                .setDefaultRequestConfig(requestConfig)
                .build();
    }

    private static String createShell(CloseableHttpClient client, String endpoint) throws IOException {
        String body = "<rsp:Shell xmlns:rsp=\"" + NS_SHELL + "\"><rsp:InputStreams>stdin</rsp:InputStreams>"
                + "<rsp:OutputStreams>stdout stderr</rsp:OutputStreams></rsp:Shell>";
        Document doc = sendSoap(client, endpoint, ACTION_CREATE, null, body);
        String shellId = findText(doc, "ShellId");
        if (shellId == null || shellId.isBlank()) {
            throw new IllegalStateException("Resposta WinRM Create não retornou ShellId.");
        }
        return shellId.trim();
    }

    private static String executeCommand(
            CloseableHttpClient client, String endpoint, String shellId, String command) throws IOException {
        String body = "<rsp:CommandLine xmlns:rsp=\"" + NS_SHELL + "\">"
                + "<rsp:Command>" + escapeXml(command) + "</rsp:Command>"
                + "</rsp:CommandLine>";
        Document doc = sendSoap(client, endpoint, ACTION_COMMAND, shellId, body);
        String commandId = findText(doc, "CommandId");
        if (commandId == null || commandId.isBlank()) {
            throw new IllegalStateException("Resposta WinRM Command não retornou CommandId.");
        }
        return commandId.trim();
    }

    private static WinRmDnsManagerClient.WinRmCommandResult receiveOutput(
            CloseableHttpClient client, String endpoint, String shellId, String commandId) throws IOException {
        StringBuilder stdOut = new StringBuilder();
        StringBuilder stdErr = new StringBuilder();
        int exitCode = 0;

        String body = "<rsp:Receive xmlns:rsp=\"" + NS_SHELL + "\">"
                + "<rsp:DesiredStream CommandId=\"" + escapeXml(commandId) + "\">stdout stderr</rsp:DesiredStream>"
                + "</rsp:Receive>";

        for (int i = 0; i < MAX_RECEIVE_ITERATIONS; i++) {
            Document doc = sendSoap(client, endpoint, ACTION_RECEIVE, shellId, body);
            appendStreams(doc, stdOut, stdErr);

            String state = findAttributeOrText(doc, "CommandState", "State");
            String exitCodeText = findText(doc, "ExitCode");
            if (exitCodeText != null && !exitCodeText.isBlank()) {
                exitCode = Integer.parseInt(exitCodeText.trim());
            }
            if (state != null && state.endsWith("/Done")) {
                return new WinRmDnsManagerClient.WinRmCommandResult(exitCode, stdOut.toString(), stdErr.toString());
            }
        }
        throw new IllegalStateException("Limite máximo de iterações WinRM Receive atingido.");
    }

    private static void deleteShellQuietly(CloseableHttpClient client, String endpoint, String shellId) {
        try {
            sendSoap(client, endpoint, ACTION_DELETE, shellId, "");
        } catch (IOException | RuntimeException ignored) {
            // Encerramento best-effort do shell remoto.
        }
    }

    private static Document sendSoap(
            CloseableHttpClient client, String endpoint, String action, String shellId, String bodyXml)
            throws IOException {
        URI endpointUri = validateEndpoint(endpoint);
        String envelope = buildSoapEnvelope(endpointUri.toASCIIString(), action, shellId, bodyXml);
        HttpHost target = new HttpHost(endpointUri.getScheme(), endpointUri.getHost(), endpointUri.getPort());
        HttpPost post = new HttpPost(WSMAN_PATH);
        post.setEntity(new StringEntity(envelope, SOAP_CONTENT_TYPE));
        return client.execute(target, post, response -> {
            int status = response.getCode();
            String responseBody = response.getEntity() != null
                    ? EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8)
                    : "";
            if (status >= 400) {
                throw new IllegalStateException("WinRM HTTP " + status + " em " + action + ": " + responseBody);
            }
            Document doc = parseXml(responseBody);
            NodeList faults = doc.getElementsByTagNameNS(NS_SOAP, "Fault");
            if (faults.getLength() > 0) {
                throw new IllegalStateException("WinRM SOAP Fault em " + action + ": "
                        + faults.item(0).getTextContent().trim());
            }
            return doc;
        });
    }

    private static String buildSoapEnvelope(String endpoint, String action, String shellId, String bodyXml) {
        String shellHeader = shellId == null
                ? ""
                : "<w:SelectorSet><w:Selector Name=\"ShellId\">" + escapeXml(shellId) + "</w:Selector></w:SelectorSet>";
        return "<s:Envelope xmlns:s=\"" + NS_SOAP + "\""
                + " xmlns:a=\"http://schemas.xmlsoap.org/ws/2004/08/addressing\""
                + " xmlns:w=\"" + NS_WSMAN + "\">"
                + "<s:Header>"
                + "<a:To>" + escapeXml(endpoint) + "</a:To>"
                + "<w:ResourceURI s:mustUnderstand=\"true\">" + RESOURCE_URI + "</w:ResourceURI>"
                + "<a:ReplyTo><a:Address s:mustUnderstand=\"true\">"
                + "http://schemas.xmlsoap.org/ws/2004/08/addressing/role/anonymous"
                + "</a:Address></a:ReplyTo>"
                + "<a:Action s:mustUnderstand=\"true\">" + action + "</a:Action>"
                + "<w:OperationTimeout>PT60S</w:OperationTimeout>"
                + "<a:MessageID>uuid:" + UUID.randomUUID() + "</a:MessageID>"
                + shellHeader
                + "</s:Header>"
                + "<s:Body>" + bodyXml + "</s:Body>"
                + "</s:Envelope>";
    }

    private static Document parseXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (ParserConfigurationException | SAXException | IOException ex) {
            throw new IllegalStateException("Falha ao interpretar resposta XML do WinRM.", ex);
        }
    }

    private static void appendStreams(Document doc, StringBuilder stdOut, StringBuilder stdErr) {
        NodeList streams = doc.getElementsByTagNameNS("*", "Stream");
        for (int i = 0; i < streams.getLength(); i++) {
            Element el = (Element) streams.item(i);
            String name = el.getAttribute("Name");
            String base64 = el.getTextContent();
            if (base64 == null || base64.isBlank()) continue;
            String decoded = new String(Base64.getDecoder().decode(base64.trim()), StandardCharsets.UTF_8);
            if ("stdout".equals(name)) stdOut.append(decoded);
            else if ("stderr".equals(name)) stdErr.append(decoded);
        }
    }

    private static String findText(Document doc, String localName) {
        NodeList nodes = doc.getElementsByTagNameNS("*", localName);
        return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent();
    }

    private static String findAttributeOrText(Document doc, String localName, String attrName) {
        NodeList nodes = doc.getElementsByTagNameNS("*", localName);
        if (nodes.getLength() == 0) return null;
        Element el = (Element) nodes.item(0);
        return el.hasAttribute(attrName) ? el.getAttribute(attrName) : el.getTextContent();
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }
}
