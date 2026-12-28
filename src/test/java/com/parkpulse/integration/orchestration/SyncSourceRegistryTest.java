package com.parkpulse.integration.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.config.SyncOrchestrationProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

class SyncSourceRegistryTest {

    @Test
    void shouldResolveOnlyEnabledAndUniqueEndpointsIncludingExtras() {
        SyncSourceEndpoint ad = endpoint(SourceType.AD, "direct:collect-ad", true);
        SyncSourceEndpoint disabledGlpi = endpoint(SourceType.GLPI, "direct:collect-glpi", false);
        SyncSourceEndpoint duplicateAd = endpoint(SourceType.AD, " direct:collect-ad ", true);
        SyncSourceEndpoint blankEndpoint = endpoint(SourceType.DNS, "   ", true);

        var props = new SyncOrchestrationProperties(null, null, List.of("direct:collect-mesh", "direct:collect-ad"));
        var registry = new SyncSourceRegistry(List.of(ad, disabledGlpi, duplicateAd, blankEndpoint), props);

        assertThat(registry.resolvePrimaryEndpoints())
                .containsExactly("direct:collect-ad");
        assertThat(registry.resolveSecondaryEndpoints())
                .containsExactly("direct:collect-mesh", "direct:collect-ad");
        assertThat(registry.resolveActiveEndpoints())
                .containsExactly("direct:collect-ad", "direct:collect-mesh");
    }

    @Test
    void shouldReturnEmptyListWhenNoEndpointsRegistered() {
        var props = new SyncOrchestrationProperties(null, null, List.of());
        var registry = new SyncSourceRegistry(List.of(), props);

        assertThat(registry.resolveActiveEndpoints()).isEmpty();
    }

    @Test
    void shouldResolveSourceTypeByEndpointUri() {
        SyncSourceEndpoint ad = endpoint(SourceType.AD, "direct:collect-ad", true);
        var props = new SyncOrchestrationProperties(null, null, List.of());
        var registry = new SyncSourceRegistry(List.of(ad), props);

        assertThat(registry.resolveSourceType("direct:collect-ad")).contains(SourceType.AD);
        assertThat(registry.resolveSourceType("direct:unknown")).isEmpty();
        assertThat(registry.resolveSourceType("   ")).isEmpty();
        assertThat(registry.resolveSourceType(null)).isEmpty();
    }

    @Test
    void shouldResolveActiveSourceTypesPrioritizingAdWithoutDuplicates() {
        SyncSourceEndpoint glpi = endpoint(SourceType.GLPI, "direct:collect-glpi", true);
        SyncSourceEndpoint dnsDisabled = endpoint(SourceType.DNS, "direct:collect-dns", false);
        SyncSourceEndpoint ad = endpoint(SourceType.AD, "direct:collect-ad", true);
        SyncSourceEndpoint adDup = endpoint(SourceType.AD, "direct:collect-ad-2", true);
        SyncSourceEndpoint nullSource = endpoint(null, "direct:collect-null", true);

        var props = new SyncOrchestrationProperties(null, null, List.of());
        var registry = new SyncSourceRegistry(List.of(glpi, dnsDisabled, ad, adDup, nullSource), props);

        assertThat(registry.resolveActiveSourceTypes()).containsExactly(SourceType.AD, SourceType.GLPI);
    }

    private static SyncSourceEndpoint endpoint(SourceType sourceType, String uri, boolean enabled) {
        return new SyncSourceEndpoint() {
            @Override
            public SourceType sourceType() {
                return sourceType;
            }

            @Override
            public String endpointUri() {
                return uri;
            }

            @Override
            public boolean enabled() {
                return enabled;
            }
        };
    }
}
