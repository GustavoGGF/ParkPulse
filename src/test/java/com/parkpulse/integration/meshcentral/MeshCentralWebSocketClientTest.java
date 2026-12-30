package com.parkpulse.integration.meshcentral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import tools.jackson.databind.ObjectMapper;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.ServerWebSocket;
import io.vertx.core.http.WebSocketFrame;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MeshCentralWebSocketClientTest {

    private Vertx vertx;
    private HttpServer server;
    private MeshCentralWebSocketClient client;

    @BeforeEach
    void setUp() {
        vertx = Vertx.vertx();
        client = new MeshCentralWebSocketClient(new ObjectMapper());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (server != null) {
            CountDownLatch latch = new CountDownLatch(1);
            server.close().onComplete(ar -> latch.countDown());
            latch.await(5, TimeUnit.SECONDS);
        }
        if (vertx != null) {
            CountDownLatch latch = new CountDownLatch(1);
            vertx.close().onComplete(ar -> latch.countDown());
            latch.await(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void shouldFetchNodesIgnoringInitialFramesAndSendingMeshAuthHeader() throws Exception {
        AtomicReference<String> receivedAuth = new AtomicReference<>();
        AtomicReference<String> receivedRequest = new AtomicReference<>();
        String nodesJson = "{\"action\":\"nodes\",\"nodes\":{\"mesh//1\":[{\"_id\":\"node//1\",\"name\":\"pc-01\"}]}}";

        int port = startServer(ws -> {
            receivedAuth.set(ws.headers().get(MeshCentralConnectorRoute.HEADER_MESH_AUTH));
            ws.writeTextMessage("{\"action\":\"serverinfo\",\"serverinfo\":{}}");
            ws.writeTextMessage("not-json");
            ws.writeTextMessage("{\"action\":\"userinfo\",\"userinfo\":{}}");
            ws.textMessageHandler(msg -> {
                receivedRequest.set(msg);
                if (MeshCentralConnectorRoute.PAYLOAD_LIST_NODES.equals(msg)) {
                    ws.writeTextMessage(nodesJson);
                }
            });
        });

        MeshCentralProperties props = new MeshCentralProperties(
                true, "ws://127.0.0.1:" + port + "/control.ashx", null, "admin", "secret", 2_000, 3_000);

        String payload = client.fetchNodesPayload(props);

        assertThat(payload).isEqualTo(nodesJson);
        assertThat(receivedAuth.get()).isEqualTo(props.buildMeshAuthHeader());
        assertThat(receivedRequest.get()).isEqualTo(MeshCentralConnectorRoute.PAYLOAD_LIST_NODES);
    }

    @Test
    void shouldReassembleFragmentedNodesResponseAndSendBearerToken() throws Exception {
        AtomicReference<String> receivedAuthorization = new AtomicReference<>();
        String part1 = "{\"action\":\"nodes\",\"nodes\":{\"mesh//1\":";
        String part2 = "[{\"_id\":\"node//2\",\"name\":\"pc-02\"}]}}";

        int port = startServer(ws -> {
            receivedAuthorization.set(ws.headers().get("Authorization"));
            ws.textMessageHandler(msg -> {
                ws.writeFrame(WebSocketFrame.textFrame(part1, false));
                ws.writeFrame(WebSocketFrame.continuationFrame(io.vertx.core.buffer.Buffer.buffer(part2), true));
            });
        });

        MeshCentralProperties props = new MeshCentralProperties(
                true, "ws://127.0.0.1:" + port + "/control.ashx", "tok-123", null, null, 2_000, 3_000);

        String payload = client.fetchNodesPayload(props);

        assertThat(payload).isEqualTo(part1 + part2);
        assertThat(receivedAuthorization.get()).isEqualTo("Bearer tok-123");
    }

    @Test
    void shouldThrowOnReadTimeoutWhenNodesFrameNeverArrives() throws Exception {
        int port = startServer(ws -> ws.writeTextMessage("{\"action\":\"serverinfo\"}"));

        MeshCentralProperties props = new MeshCentralProperties(
                true, "ws://127.0.0.1:" + port + "/control.ashx", "tok-123", null, null, 2_000, 300);

        assertThatThrownBy(() -> client.fetchNodesPayload(props))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Timed out");
    }

    @Test
    void shouldThrowWhenServerClosesBeforeReturningNodes() throws Exception {
        int port = startServer(ws -> ws.textMessageHandler(msg -> ws.close((short) 1000, "bye")));

        MeshCentralProperties props = new MeshCentralProperties(
                true, "ws://127.0.0.1:" + port + "/control.ashx", "tok-123", null, null, 2_000, 3_000);

        assertThatThrownBy(() -> client.fetchNodesPayload(props))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("closed before returning nodes");
    }

    @Test
    void shouldValidatePropertiesAndScheme() {
        assertThatThrownBy(() -> client.fetchNodesPayload(null))
                .isInstanceOf(IllegalArgumentException.class);

        MeshCentralProperties unconfigured = new MeshCentralProperties(
                true, "ws://127.0.0.1/control.ashx", null, null, null, 1_000, 1_000);
        assertThatThrownBy(() -> client.fetchNodesPayload(unconfigured))
                .isInstanceOf(IllegalArgumentException.class);

        MeshCentralProperties invalidScheme = new MeshCentralProperties(
                true, "https://mesh.example.local/control.ashx", "tok", null, null, 1_000, 1_000);
        assertThatThrownBy(() -> client.fetchNodesPayload(invalidScheme))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ws:// or wss://");

        assertThatThrownBy(() -> client.parseWebSocketUri(" "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.parseWebSocketUri("ws:///control.ashx"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://user:pass@mesh.local/control.ashx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("user info");
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://169.254.169.254/latest/meta-data"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://0.0.0.0/control.ashx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://[fe80::1]/control.ashx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://[::]/control.ashx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://224.0.0.1/control.ashx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://mesh.corp.local/control.ashx#frag"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("fragment");
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://mesh.corp.local/control.ashx?a=1\n2"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://mesh.corp.local:70000/control.ashx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("port");
        assertThatThrownBy(() -> client.parseWebSocketUri("ws://mesh.corp.local/../admin"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("path");
        assertThat(client.parseWebSocketUri("wss://mesh.corp.local:443/control.ashx").toString())
                .isEqualTo("wss://mesh.corp.local:443/control.ashx");
    }

    private int startServer(Consumer<ServerWebSocket> wsHandler) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        server = vertx.createHttpServer().webSocketHandler(wsHandler::accept);
        AtomicReference<Throwable> error = new AtomicReference<>();
        server.listen(0, "127.0.0.1").onComplete(ar -> {
            if (ar.failed()) {
                error.set(ar.cause());
            }
            latch.countDown();
        });
        latch.await(5, TimeUnit.SECONDS);
        if (error.get() != null) {
            throw new IllegalStateException("Failed to start embedded WebSocket server", error.get());
        }
        return server.actualPort();
    }
}
