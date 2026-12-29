package com.parkpulse.integration.custom.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.AuthConfig;
import com.parkpulse.integration.custom.CustomConnectorAdapter;
import com.parkpulse.integration.custom.CustomConnectorAdapterRegistry;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.CustomConnectorExecutionService;
import com.parkpulse.integration.custom.FieldMappingConfig;
import com.parkpulse.integration.custom.LdapProtocolConfig;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.RestProtocolConfig;
import com.parkpulse.integration.custom.SqlProtocolConfig;
import com.parkpulse.integration.custom.WebSocketProtocolConfig;
import com.parkpulse.integration.custom.mapping.JsonPathExtractor;
import com.parkpulse.integration.custom.mapping.UniversalAssetSnapshotMapper;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.service.CustomConnectorConfigService;
import com.parkpulse.service.CustomConnectorFormMapper;
import com.parkpulse.service.CustomConnectorTestResult;
import com.parkpulse.service.CustomConnectorTestService;
import com.parkpulse.service.ReconciliationPolicy;
import com.parkpulse.service.ReconciliationService;
import com.parkpulse.web.CustomConnectorForm;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class WebSocketAndBranchBoostTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void webSocketAdapterShouldConnectSendAndParseMatchingFrame() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            int port = server.getLocalPort();
            ExecutorService pool = Executors.newSingleThreadExecutor();
            pool.submit(() -> {
                try (Socket socket = server.accept()) {
                    BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    String key = null;
                    String line;
                    while ((line = in.readLine()) != null && !line.isEmpty()) {
                        if (line.toLowerCase().startsWith("sec-websocket-key:")) {
                            key = line.split(":", 2)[1].trim();
                        }
                    }
                    String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                            .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.UTF_8)));
                    OutputStream out = socket.getOutputStream();
                    String handshake = "HTTP/1.1 101 Switching Protocols\r\n"
                            + "Upgrade: websocket\r\n"
                            + "Connection: Upgrade\r\n"
                            + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n";
                    out.write(handshake.getBytes(StandardCharsets.UTF_8));
                    out.flush();

                    sendTextFrame(out, "{\"action\":\"heartbeat\"}");
                    sendTextFrame(out, "{\"action\":\"nodes\",\"data\":[{\"hostname\":\"PC-WS-1\"},{\"hostname\":\"PC-WS-2\"}]}");
                    Thread.sleep(200);
                } catch (Exception ignored) {
                }
            });

            try {
                WebSocketCustomConnectorAdapter adapter = new WebSocketCustomConnectorAdapter(objectMapper);
                CustomConnectorDefinition def = new CustomConnectorDefinition(
                        1L, "WS_TEST", "WS Test", CustomConnectorCategory.REMOTE_ACCESS, true,
                        CustomConnectorProtocol.WEBSOCKET, CustomConnectorAuthType.WS_AUTH_MESSAGE,
                        3000, 3000, false,
                        RestProtocolConfig.empty(), LdapProtocolConfig.empty(), SqlProtocolConfig.empty(),
                        new WebSocketProtocolConfig("ws://127.0.0.1:" + port + "/ws",
                                "{\"action\":\"nodes\"}", "$.action", "nodes"),
                        AuthConfig.empty(),
                        new FieldMappingConfig("$.data", "hostname", "", "", "", "", "", "", "",
                                "ISO_8601", "", "UTC", Map.of(), "", ""),
                        Map.of("authMessage", "{\"action\":\"auth\"}"), true, ReconciliationPolicy.DEFAULT);

                List<RawAssetRecord> records = adapter.fetchRecords(def, 1);
                assertThat(records).hasSize(1);
                assertThat(records.get(0).rawJson()).contains("PC-WS-1");
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void configAndTestServiceShouldCoverToggleDeleteEmptyAndFailureBranches() throws Exception {
        CustomConnectorConfigRepository repo = mock(CustomConnectorConfigRepository.class);
        SourceRecordRepository recRepo = mock(SourceRecordRepository.class);
        ReconciliationService recService = mock(ReconciliationService.class);
        CustomConnectorAdapter adapter = mock(CustomConnectorAdapter.class);
        when(adapter.protocol()).thenReturn(CustomConnectorProtocol.REST);

        Instant now = Instant.parse("2026-12-29T10:00:00Z");
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        SecretCipherService cipher = new SecretCipherService("test-key-branch-boost-123456789");
        CustomConnectorFormMapper formMapper = new CustomConnectorFormMapper(objectMapper);
        CustomConnectorAdapterRegistry registry = new CustomConnectorAdapterRegistry(List.of(adapter));
        UniversalAssetSnapshotMapper snapshotMapper = new UniversalAssetSnapshotMapper(objectMapper);
        CustomConnectorExecutionService execService = new CustomConnectorExecutionService(
                repo, registry, snapshotMapper, cipher, objectMapper);
        CustomConnectorConfigService configService = new CustomConnectorConfigService(
                repo, recRepo, recService, formMapper, execService, cipher, objectMapper, clock);
        CustomConnectorTestService testService = new CustomConnectorTestService(
                repo, formMapper, execService, registry, snapshotMapper);

        CustomConnectorConfig cfg = new CustomConnectorConfig("DEMO", now);
        ReflectionTestUtils.setField(cfg, "id", 5L);
        when(repo.findById(5L)).thenReturn(Optional.of(cfg));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(configService.hasSavedSecrets(null)).isFalse();
        assertThat(configService.hasSavedSecrets(5L)).isFalse();
        assertThat(configService.toggleEnabled(5L).isEnabled()).isTrue();
        configService.delete(5L);

        CustomConnectorForm form = new CustomConnectorForm();
        form.setId(5L);
        form.setSourceKey("DEMO");
        form.setProtocol(CustomConnectorProtocol.REST);

        when(adapter.fetchRecords(any(), any(Integer.class))).thenReturn(List.of());
        CustomConnectorTestResult emptyRes = testService.test(form);
        assertThat(emptyRes.success()).isTrue();
        assertThat(emptyRes.rawCount()).isZero();

        when(adapter.fetchRecords(any(), any(Integer.class))).thenThrow(new IllegalStateException("boom"));
        CustomConnectorTestResult failRes = testService.test(form);
        assertThat(failRes.success()).isFalse();
        assertThat(failRes.message()).contains("boom");

        // Extra JsonPath branches
        var root = objectMapper.readTree("{\"items\":[{\"v\":\"a\"},{\"v\":\"b\"}],\"emptyArr\":[]}");
        assertThat(JsonPathExtractor.extractNode(root, "$.items[*]")).isNotNull();
        assertThat(JsonPathExtractor.extractText(root, "$.emptyArr")).isNull();
        assertThat(JsonPathExtractor.extractNode(root, "$.items.0")).isNull();
    }

    private static void sendTextFrame(OutputStream out, String text) throws Exception {
        byte[] payload = text.getBytes(StandardCharsets.UTF_8);
        out.write(0x81);
        out.write(payload.length);
        out.write(payload);
        out.flush();
    }
}
