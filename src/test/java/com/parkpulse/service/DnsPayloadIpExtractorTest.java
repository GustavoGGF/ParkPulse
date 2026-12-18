package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DnsPayloadIpExtractorTest {

    private final DnsPayloadIpExtractor extractor = new DnsPayloadIpExtractor(new ObjectMapper());

    @Test
    void shouldExtractAndNormalizeSingleIpFields() {
        Set<String> ips = extractor.extractIps("{\"ip\":\" 10.0.0.10 \",\"ipAddress\":\"10.0.0.11\",\"address\":\"10.0.0.12\"}");
        assertThat(ips).containsExactlyInAnyOrder("10.0.0.10", "10.0.0.11", "10.0.0.12");
    }

    @Test
    void shouldExtractIpsFromArrayFields() {
        Set<String> ips = extractor.extractIps("{\"ips\":[\"192.168.1.5\",\"\"],\"addresses\":[\"FE80::1\",\"192.168.1.6\"]}");
        assertThat(ips).containsExactlyInAnyOrder("192.168.1.5", "fe80::1", "192.168.1.6");
    }

    @Test
    void shouldReturnEmptySetForNullBlankInvalidOrNonObjectJson() {
        assertThat(extractor.extractIps(null)).isEmpty();
        assertThat(extractor.extractIps("   ")).isEmpty();
        assertThat(extractor.extractIps("{invalid-json")).isEmpty();
        assertThat(extractor.extractIps("[\"10.0.0.1\"]")).isEmpty();
        assertThat(extractor.extractIps("{\"ip\":123,\"ips\":\"not-an-array\"}")).isEmpty();
    }
}
