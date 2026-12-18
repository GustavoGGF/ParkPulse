package com.parkpulse.integration.glpi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class GlpiPropertiesTest {

    @Test
    void shouldApplyDefaultsAndNormalizeBaseUrl() {
        GlpiProperties props = new GlpiProperties(
                true,
                "  https://glpi.corp.local/apirest.php///  ",
                "  app-secret  ",
                "  user-secret  ",
                0,
                0,
                0);

        assertThat(props.enabled()).isTrue();
        assertThat(props.baseUrl()).isEqualTo("https://glpi.corp.local/apirest.php");
        assertThat(props.appToken()).isEqualTo("app-secret");
        assertThat(props.userToken()).isEqualTo("user-secret");
        assertThat(props.pageSize()).isEqualTo(200);
        assertThat(props.connectTimeoutMs()).isEqualTo(5_000);
        assertThat(props.readTimeoutMs()).isEqualTo(15_000);
        assertThat(props.isConfigured()).isTrue();
    }

    @Test
    void shouldMaskSecretsInToString() {
        GlpiProperties props = new GlpiProperties(
                true, "https://glpi.corp.local/apirest.php", "my-app-token", "my-user-token", 100, 1000, 2000);

        String rendered = props.toString();
        assertThat(rendered).doesNotContain("my-app-token");
        assertThat(rendered).doesNotContain("my-user-token");
        assertThat(rendered).contains("appToken=***");
        assertThat(rendered).contains("userToken=***");
    }

    @Test
    void shouldReportNotConfiguredWhenAnyRequiredFieldIsMissing() {
        assertThat(new GlpiProperties(true, null, "app", "user", 10, 10, 10).isConfigured()).isFalse();
        assertThat(new GlpiProperties(true, "https://glpi.local", "  ", "user", 10, 10, 10).isConfigured()).isFalse();
        assertThat(new GlpiProperties(true, "https://glpi.local", "app", "", 10, 10, 10).isConfigured()).isFalse();
        assertThat(new GlpiProperties(true, "///", "app", "user", 10, 10, 10).isConfigured()).isFalse();
    }

    @Test
    void shouldRejectNegativeNumericSettings() {
        assertThatThrownBy(() -> new GlpiProperties(true, "https://glpi.local", "a", "u", -1, 10, 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GlpiProperties(true, "https://glpi.local", "a", "u", 10, -1, 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GlpiProperties(true, "https://glpi.local", "a", "u", 10, 10, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}