package com.parkpulse.integration.meshcentral;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MeshCentralConnectionTesterTest {

    private final MeshCentralConnectionTester tester = new MeshCentralConnectionTester();

    @Test
    void shouldFailWhenPropertiesAreNullOrNotConfigured() {
        assertThat(tester.test(null).success()).isFalse();

        MeshCentralProperties unconfigured = new MeshCentralProperties(
                true, "wss://mesh.local/control.ashx", null, null, null, 1000, 1000);
        MeshCentralConnectionTestResult result = tester.test(unconfigured);
        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("credenciais");
    }

    @Test
    void shouldFailWhenSchemeIsNotWebSocket() {
        MeshCentralProperties invalidScheme = new MeshCentralProperties(
                true, "https://mesh.local/control.ashx", "token", null, null, 1000, 1000);

        MeshCentralConnectionTestResult result = tester.test(invalidScheme);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("ws:// ou wss://");
    }

    @Test
    void shouldFailGracefullyWhenUriIsInvalid() {
        MeshCentralProperties invalidUri = new MeshCentralProperties(
                true, "wss://mesh local/control.ashx", "token", null, null, 1000, 1000);

        MeshCentralConnectionTestResult result = tester.test(invalidUri);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("inválida");
    }

    @Test
    void shouldFailWhenConnectionIsRefused() {
        MeshCentralProperties refused = new MeshCentralProperties(
                true, "ws://127.0.0.1:1/control.ashx", null, "user", "pass", 600, 1000);

        MeshCentralConnectionTestResult result = tester.test(refused);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("Falha ao conectar");
    }

    @Test
    void shouldRejectDisallowedHostsUserInfoAndPathTraversal() {
        MeshCentralProperties metadata = new MeshCentralProperties(
                true, "ws://169.254.169.254/latest/meta-data", "token", null, null, 1000, 1000);
        assertThat(tester.test(metadata).success()).isFalse();
        assertThat(tester.test(metadata).message()).contains("inválida ou não permitida");

        MeshCentralProperties userInfo = new MeshCentralProperties(
                true, "wss://user:pass@mesh.local/control.ashx", "token", null, null, 1000, 1000);
        assertThat(tester.test(userInfo).success()).isFalse();
        assertThat(tester.test(userInfo).message()).contains("inválida ou não permitida");

        MeshCentralProperties traversal = new MeshCentralProperties(
                true, "wss://mesh.local/a/../control.ashx", "token", null, null, 1000, 1000);
        assertThat(tester.test(traversal).success()).isFalse();
        assertThat(tester.test(traversal).message()).contains("inválida ou não permitida");
    }
}
