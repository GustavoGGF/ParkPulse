package com.parkpulse.integration.normalization;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IdentityNormalizerTest {

    @Test
    void normalizeHostnameShouldStripDomainUppercaseAndSanitize() {
        assertThat(IdentityNormalizer.normalizeHostname("  pc-fin-01.corp.local  ")).isEqualTo("PC-FIN-01");
        assertThat(IdentityNormalizer.normalizeHostname("wks_02$#.internal.net")).isEqualTo("WKS02");
        assertThat(IdentityNormalizer.normalizeHostname("--srv-app-01--")).isEqualTo("SRV-APP-01");
        assertThat(IdentityNormalizer.normalizeHostname("nb-ti-09")).isEqualTo("NB-TI-09");
    }

    @Test
    void normalizeHostnameShouldReturnNullForBlankOrInvalidInputs() {
        assertThat(IdentityNormalizer.normalizeHostname(null)).isNull();
        assertThat(IdentityNormalizer.normalizeHostname("")).isNull();
        assertThat(IdentityNormalizer.normalizeHostname("   ")).isNull();
        assertThat(IdentityNormalizer.normalizeHostname("...corp.local")).isNull();
        assertThat(IdentityNormalizer.normalizeHostname("---")).isNull();
        assertThat(IdentityNormalizer.normalizeHostname("@#$%")).isNull();
    }

    @Test
    void normalizeFqdnShouldLowercaseStripTrailingDotsAndWhitespace() {
        assertThat(IdentityNormalizer.normalizeFqdn("  PC-FIN-01.CORP.LOCAL.  ")).isEqualTo("pc-fin-01.corp.local");
        assertThat(IdentityNormalizer.normalizeFqdn("srv01.example.com..")).isEqualTo("srv01.example.com");
        assertThat(IdentityNormalizer.normalizeFqdn("  pc 01 . local ")).isEqualTo("pc01.local");
    }

    @Test
    void normalizeFqdnShouldReturnNullForBlankOrDotsOnly() {
        assertThat(IdentityNormalizer.normalizeFqdn(null)).isNull();
        assertThat(IdentityNormalizer.normalizeFqdn("")).isNull();
        assertThat(IdentityNormalizer.normalizeFqdn("   ")).isNull();
        assertThat(IdentityNormalizer.normalizeFqdn("...")).isNull();
    }

    @Test
    void normalizeSerialNumberShouldUppercaseAndRemoveWhitespace() {
        assertThat(IdentityNormalizer.normalizeSerialNumber("  abc-123 456  ")).isEqualTo("ABC-123456");
        assertThat(IdentityNormalizer.normalizeSerialNumber("sn98765")).isEqualTo("SN98765");
    }

    @Test
    void normalizeSerialNumberShouldReturnNullForBlankInputs() {
        assertThat(IdentityNormalizer.normalizeSerialNumber(null)).isNull();
        assertThat(IdentityNormalizer.normalizeSerialNumber("")).isNull();
        assertThat(IdentityNormalizer.normalizeSerialNumber("   ")).isNull();
    }

    @Test
    void normalizeMacAddressShouldFormatCanonicalColonSeparatedUppercase() {
        assertThat(IdentityNormalizer.normalizeMacAddress("aa:bb:cc:dd:ee:ff")).isEqualTo("AA:BB:CC:DD:EE:FF");
        assertThat(IdentityNormalizer.normalizeMacAddress("aa-bb-cc-dd-ee-ff")).isEqualTo("AA:BB:CC:DD:EE:FF");
        assertThat(IdentityNormalizer.normalizeMacAddress("aabb.ccdd.eeff")).isEqualTo("AA:BB:CC:DD:EE:FF");
        assertThat(IdentityNormalizer.normalizeMacAddress("  001122334455  ")).isEqualTo("00:11:22:33:44:55");
    }

    @Test
    void normalizeMacAddressShouldReturnNullForInvalidOrBlankInputs() {
        assertThat(IdentityNormalizer.normalizeMacAddress(null)).isNull();
        assertThat(IdentityNormalizer.normalizeMacAddress("")).isNull();
        assertThat(IdentityNormalizer.normalizeMacAddress("   ")).isNull();
        assertThat(IdentityNormalizer.normalizeMacAddress("aa:bb:cc:dd:ee")).isNull();
        assertThat(IdentityNormalizer.normalizeMacAddress("aa:bb:cc:dd:ee:ff:00")).isNull();
        assertThat(IdentityNormalizer.normalizeMacAddress("zz:bb:cc:dd:ee:ff")).isNull();
    }
}