package com.parkpulse.integration.meshcentral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class MeshCentralPropertiesTest {

    @Test
    void shouldApplyDefaultsAndNormalizeUrl() {
        MeshCentralProperties props = new MeshCentralProperties(
                true, " wss://mesh.example.local/control.ashx/// ", "secret-token", null, null, 0, 0);

        assertThat(props.enabled()).isTrue();
        assertThat(props.url()).isEqualTo("wss://mesh.example.local/control.ashx");
        assertThat(props.connectTimeoutMs()).isEqualTo(5_000);
        assertThat(props.readTimeoutMs()).isEqualTo(15_000);
        assertThat(props.isConfigured()).isTrue();
        assertThat(props.toCamelWebsocketUri())
                .startsWith("vertx-websocket:mesh.example.local:443/control.ashx?")
                .contains("handshakeTimeout=5000")
                .contains("clientOptions=#meshCentralSslClientOptions")
                .doesNotContain("sslContextParameters");
        assertThat(props.buildMeshAuthHeader()).isNull();
    }

    @Test
    void shouldKeepExplicitPortForWssUrl() {
        MeshCentralProperties props = new MeshCentralProperties(
                true, "wss://mesh.example.local:8443/control.ashx", "secret-token", null, null, 4000, 8000);

        assertThat(props.toCamelWebsocketUri())
                .startsWith("vertx-websocket:mesh.example.local:8443/control.ashx?")
                .contains("handshakeTimeout=4000")
                .contains("clientOptions=#meshCentralSslClientOptions")
                .doesNotContain("sslContextParameters");
    }

    @Test
    void shouldBuildMeshAuthHeaderAndMaskSecretsInToString() {
        MeshCentralProperties props = new MeshCentralProperties(
                true, "ws://mesh.example.local/control.ashx", null, "parkpulse", "s3cr3t", 3000, 9000);

        assertThat(props.isConfigured()).isTrue();
        assertThat(props.toCamelWebsocketUri())
                .startsWith("vertx-websocket:mesh.example.local/control.ashx?")
                .doesNotContain("clientOptions")
                .doesNotContain("sslContextParameters");

        String expectedUser = Base64.getEncoder().encodeToString("parkpulse".getBytes(StandardCharsets.UTF_8));
        String expectedPass = Base64.getEncoder().encodeToString("s3cr3t".getBytes(StandardCharsets.UTF_8));
        assertThat(props.buildMeshAuthHeader()).isEqualTo(expectedUser + "," + expectedPass);

        String rendered = props.toString();
        assertThat(rendered).contains("password=***").doesNotContain("s3cr3t");
    }

    @Test
    void shouldReportNotConfiguredWhenMissingUrlOrCredentials() {
        MeshCentralProperties noUrl = new MeshCentralProperties(true, "  ", "token", null, null, 1000, 1000);
        MeshCentralProperties noCreds = new MeshCentralProperties(true, "wss://mesh.local/control.ashx", null, "user", null, 1000, 1000);

        assertThat(noUrl.isConfigured()).isFalse();
        assertThat(noUrl.toCamelWebsocketUri()).isNull();
        assertThat(noCreds.isConfigured()).isFalse();
    }

    @Test
    void shouldRejectNegativeTimeouts() {
        assertThatThrownBy(() -> new MeshCentralProperties(true, "wss://mesh.local", "tok", null, null, -1, 1000))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("connectTimeoutMs");
        assertThatThrownBy(() -> new MeshCentralProperties(true, "wss://mesh.local", "tok", null, null, 1000, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("readTimeoutMs");
    }
}
