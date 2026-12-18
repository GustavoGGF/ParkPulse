package com.parkpulse.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SecretCipherServiceTest {

    private final SecretCipherService cipher = new SecretCipherService("super-secret-master-key");

    @Test
    void encryptAndDecryptShouldRoundTripPlaintext() {
        String encrypted = cipher.encrypt("AdService@2026!");
        assertThat(encrypted).isNotBlank().contains(":");
        assertThat(encrypted).doesNotContain("AdService@2026!");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("AdService@2026!");
    }

    @Test
    void encryptShouldUseRandomIvPerCall() {
        String first = cipher.encrypt("same-password");
        String second = cipher.encrypt("same-password");
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void encryptAndDecryptShouldReturnNullForNullOrBlank() {
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.encrypt("   ")).isNull();
        assertThat(cipher.decrypt(null)).isNull();
        assertThat(cipher.decrypt("   ")).isNull();
    }

    @Test
    void decryptShouldFailOnMalformedOrTamperedPayload() {
        assertThatThrownBy(() -> cipher.decrypt("invalid-without-colon"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cipher.decrypt("YWJj:ZGVm"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void constructorShouldRejectBlankKey() {
        assertThatThrownBy(() -> new SecretCipherService(" "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
