package com.parkpulse.integration.meshcentral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MeshCentralResponseParserTest {

    private final MeshCentralResponseParser parser = new MeshCentralResponseParser(new ObjectMapper());

    @Test
    void shouldParseOnlineAndOfflineNodesAcrossGroups() {
        String json = """
                {
                  "action": "nodes",
                  "nodes": {
                    "mesh//group1": [
                      {
                        "_id": "node//1",
                        "name": "pc-fin-01",
                        "host": "pc-fin-01.corp.local",
                        "osdesc": "Windows 11 Pro",
                        "serial": "SN-001",
                        "mac": "aa-bb-cc-dd-ee-01",
                        "conn": 1,
                        "lastconnect": 1734520000000
                      },
                      {
                        "_id": "node//2",
                        "name": "pc-hr-02",
                        "conn": 0,
                        "lastconnect": 1734510000
                      }
                    ],
                    "mesh//group2": [
                      {
                        "_id": "node//3",
                        "name": "srv-app-01",
                        "online": true,
                        "lastconnect": "2026-12-18T12:00:00Z"
                      },
                      {
                        "_id": "node//ignored"
                      }
                    ]
                  }
                }
                """;

        List<MeshCentralNodeEntry> entries = parser.parseNodes(json);

        assertThat(entries).hasSize(3);
        assertThat(entries.get(0).name()).isEqualTo("pc-fin-01");
        assertThat(entries.get(0).online()).isTrue();
        assertThat(entries.get(0).lastConnect()).isEqualTo(Instant.ofEpochMilli(1734520000000L));

        assertThat(entries.get(1).name()).isEqualTo("pc-hr-02");
        assertThat(entries.get(1).online()).isFalse();
        assertThat(entries.get(1).lastConnect()).isEqualTo(Instant.ofEpochSecond(1734510000L));

        assertThat(entries.get(2).name()).isEqualTo("srv-app-01");
        assertThat(entries.get(2).online()).isTrue();
        assertThat(entries.get(2).lastConnect()).isEqualTo(Instant.parse("2026-12-18T12:00:00Z"));
    }

    @Test
    void shouldReturnEmptyListWhenNodesFieldMissing() {
        assertThat(parser.parseNodes("{\"action\":\"pong\"}")).isEmpty();
    }

    @Test
    void shouldThrowExceptionForBlankOrMalformedJson() {
        assertThatThrownBy(() -> parser.parseNodes("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
        assertThatThrownBy(() -> parser.parseNodes("{invalid"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid JSON");
    }

    @Test
    void shouldHandleEdgeCasesInNodeFieldsAndTimestamps() {
        String json = """
                {
                  "action": "nodes",
                  "nodes": {
                    "mesh//edge": [
                      "not-an-object",
                      {
                        "_id": "node//edge1",
                        "name": "   ",
                        "host": "edge-01.corp.local",
                        "osdesc": null,
                        "lastconnect": 0
                      },
                      {
                        "_id": "node//edge2",
                        "name": "edge-02",
                        "lastconnect": "not-a-date"
                      },
                      {
                        "_id": "node//edge3",
                        "name": "edge-03",
                        "lastconnect": "   "
                      }
                    ]
                  }
                }
                """;

        List<MeshCentralNodeEntry> entries = parser.parseNodes(json);

        assertThat(entries).hasSize(3);
        assertThat(entries.get(0).name()).isNull();
        assertThat(entries.get(0).host()).isEqualTo("edge-01.corp.local");
        assertThat(entries.get(0).online()).isFalse();
        assertThat(entries.get(0).lastConnect()).isNull();
        assertThat(entries.get(1).lastConnect()).isNull();
        assertThat(entries.get(2).lastConnect()).isNull();
    }
}
