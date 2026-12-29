package com.parkpulse.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.service.DnsPayloadIpExtractor;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClientHostnameResolverTest {

    @Mock
    private SourceRecordRepository sourceRecordRepository;

    private final DnsPayloadIpExtractor ipExtractor = new DnsPayloadIpExtractor(new ObjectMapper());

    @Test
    void resolvesHostnameFromMostRecentInventoryRecord() throws Exception {
        Instant older = Instant.parse("2026-12-01T10:00:00Z");
        Instant newer = Instant.parse("2026-12-10T10:00:00Z");

        Machine oldMachine = machineWithId(1L, "OLD-PC", older);
        Machine newMachine = machineWithId(2L, "WS-FINANCE-01", newer);
        SourceRecord r1 = new SourceRecord(oldMachine, SourceType.DNS, "ACTIVE", older, "{\"ip\":\"10.0.0.50\"}", older);
        SourceRecord r2 = new SourceRecord(newMachine, SourceType.DNS, "ACTIVE", newer, "{\"ips\":[\"10.0.0.50\"]}", newer);

        when(sourceRecordRepository.findAllWithMachine()).thenReturn(List.of(r1, r2));

        ClientHostnameResolver resolver = new ClientHostnameResolver(
                sourceRecordRepository, ipExtractor, ip -> "should-not-be-called.local");

        ClientHostnameResolver.ResolvedHost resolved = resolver.resolve("10.0.0.50");
        assertThat(resolved.hostname()).isEqualTo("WS-FINANCE-01");
        assertThat(resolved.machineId()).isEqualTo(2L);
    }

    @Test
    void fallsBackToReverseDnsWhenNotFoundInInventory() {
        when(sourceRecordRepository.findAllWithMachine()).thenReturn(List.of());

        ClientHostnameResolver resolver = new ClientHostnameResolver(
                sourceRecordRepository, ipExtractor, ip -> "nb-dev-01.corp.local");

        ClientHostnameResolver.ResolvedHost resolved = resolver.resolve("10.0.0.77");
        assertThat(resolved.hostname()).isEqualTo("nb-dev-01.corp.local");
        assertThat(resolved.machineId()).isNull();
    }

    @Test
    void returnsUnresolvedWhenReverseDnsEchoesIpOrThrows() {
        when(sourceRecordRepository.findAllWithMachine()).thenReturn(List.of());

        ClientHostnameResolver echoing = new ClientHostnameResolver(
                sourceRecordRepository, ipExtractor, ip -> ip);
        assertThat(echoing.resolve("10.0.0.88")).isEqualTo(ClientHostnameResolver.ResolvedHost.UNRESOLVED);

        ClientHostnameResolver throwing = new ClientHostnameResolver(
                sourceRecordRepository, ipExtractor, ip -> {
                    throw new IllegalStateException("dns down");
                });
        assertThat(throwing.resolve("10.0.0.88")).isEqualTo(ClientHostnameResolver.ResolvedHost.UNRESOLVED);
    }

    @Test
    void returnsUnresolvedForBlankOrUnknownIp() {
        ClientHostnameResolver resolver = new ClientHostnameResolver(
                sourceRecordRepository, ipExtractor, ip -> "unused.local");
        assertThat(resolver.resolve(null)).isEqualTo(ClientHostnameResolver.ResolvedHost.UNRESOLVED);
        assertThat(resolver.resolve("  ")).isEqualTo(ClientHostnameResolver.ResolvedHost.UNRESOLVED);
        assertThat(resolver.resolve("Desconhecido")).isEqualTo(ClientHostnameResolver.ResolvedHost.UNRESOLVED);
    }

    private Machine machineWithId(Long id, String hostname, Instant seenAt) throws Exception {
        Machine machine = new Machine(hostname.toLowerCase(), hostname, InactivityBand.ACTIVE, seenAt);
        Field idField = Machine.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(machine, id);
        return machine;
    }
}
