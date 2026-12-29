package com.parkpulse.integration.orchestration;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.integration.config.SyncOrchestrationProperties;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.service.SyncRunService;
import java.time.Instant;
import java.util.List;
import org.apache.camel.Exchange;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SyncDeadLetterProcessorTest {

    private SyncRunService syncRunService;
    private SyncSourceRegistry syncSourceRegistry;
    private SyncDeadLetterProcessor processor;
    private DefaultCamelContext camelContext;

    @BeforeEach
    void setUp() {
        syncRunService = mock(SyncRunService.class);
        SyncSourceEndpoint adEndpoint = new SyncSourceEndpoint() {
            @Override
            public SourceType sourceType() {
                return SourceType.AD;
            }

            @Override
            public String endpointUri() {
                return "direct:collect-ad";
            }
        };
        syncSourceRegistry = new SyncSourceRegistry(
                List.of(adEndpoint), new SyncOrchestrationProperties(null, null, List.of()));
        processor = new SyncDeadLetterProcessor(syncRunService, syncSourceRegistry);
        camelContext = new DefaultCamelContext();
    }

    @Test
    void shouldRecordSyncRunFailureFromSourceTypeHeaderEnum() {
        SyncRun started = mockRun(10L, SourceType.GLPI);
        when(syncRunService.startRun(SourceType.GLPI)).thenReturn(started);

        Exchange exchange = new DefaultExchange(camelContext);
        exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, SourceType.GLPI);
        exchange.setProperty(Exchange.EXCEPTION_CAUGHT, new IllegalStateException("GLPI timeout"));

        processor.process(exchange);

        verify(syncRunService).startRun(SourceType.GLPI);
        verify(syncRunService).finishRun(10L, 0, 1, "GLPI timeout");
    }

    @Test
    void shouldRecordSyncRunFailureFromSourceTypeHeaderStringAndFallbackMessage() {
        SyncRun started = mockRun(11L, SourceType.DNS);
        when(syncRunService.startRun(SourceType.DNS)).thenReturn(started);

        Exchange exchange = new DefaultExchange(camelContext);
        exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, "dns");
        exchange.setProperty(Exchange.EXCEPTION_CAUGHT, new RuntimeException());

        processor.process(exchange);

        verify(syncRunService).startRun(SourceType.DNS);
        verify(syncRunService).finishRun(11L, 0, 1, "RuntimeException");
    }

    @Test
    void shouldResolveSourceTypeFromAssetSnapshotBody() {
        SyncRun started = mockRun(12L, SourceType.MESHCENTRAL);
        when(syncRunService.startRun(SourceType.MESHCENTRAL)).thenReturn(started);

        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.MESHCENTRAL, "PC-01", null, null, null, null, "ONLINE", Instant.now(), "{}");
        Exchange exchange = new DefaultExchange(camelContext);
        exchange.getIn().setBody(snapshot);
        exchange.setProperty(Exchange.EXCEPTION_CAUGHT, new IllegalArgumentException("Invalid payload"));

        processor.process(exchange);

        verify(syncRunService).startRun(SourceType.MESHCENTRAL);
        verify(syncRunService).finishRun(12L, 0, 1, "Invalid payload");
    }

    @Test
    void shouldResolveSourceTypeFromFailureEndpointAndHandleUnknownCause() {
        SyncRun started = mockRun(13L, SourceType.AD);
        when(syncRunService.startRun(SourceType.AD)).thenReturn(started);

        Exchange exchange = new DefaultExchange(camelContext);
        exchange.setProperty(Exchange.FAILURE_ENDPOINT, "direct:collect-ad");

        processor.process(exchange);

        verify(syncRunService).startRun(SourceType.AD);
        verify(syncRunService).finishRun(13L, 0, 1, "Unknown sync error");
    }

    @Test
    void shouldRecordSyncRunFailureForCustomSourceKeyHeader() {
        SyncRun started = new SyncRun("CROWDSTRIKE", Instant.now());
        org.springframework.test.util.ReflectionTestUtils.setField(started, "id", 99L);
        when(syncRunService.startRun("CROWDSTRIKE")).thenReturn(started);

        Exchange exchange = new DefaultExchange(camelContext);
        exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, "crowdstrike");
        exchange.setProperty(Exchange.EXCEPTION_CAUGHT, new IllegalStateException("EDR timeout"));

        processor.process(exchange);

        verify(syncRunService).startRun("CROWDSTRIKE");
        verify(syncRunService).finishRun(99L, 0, 1, "EDR timeout");
    }

    @Test
    void shouldFinishExistingSyncRunFromHeaderWithProcessedCount() {
        Exchange exchange = new DefaultExchange(camelContext);
        exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, SourceType.DNS);
        exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, 42L);
        exchange.setProperty(SyncOrchestratorRoute.PROP_PROCESSED_COUNT, new java.util.concurrent.atomic.AtomicInteger(3));
        exchange.setProperty(Exchange.EXCEPTION_CAUGHT, new IllegalStateException("WinRM fault"));

        processor.process(exchange);

        verify(syncRunService).finishRun(42L, 3, 1, "WinRM fault");
    }

    @Test
    void shouldFinishExistingSyncRunFromExchangeProperty() {
        Exchange exchange = new DefaultExchange(camelContext);
        exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, SourceType.MESHCENTRAL);
        exchange.setProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, 55L);
        exchange.setProperty(Exchange.EXCEPTION_CAUGHT, new IllegalStateException("WS 301"));

        processor.process(exchange);

        verify(syncRunService).finishRun(55L, 0, 1, "WS 301");
    }

    private static SyncRun mockRun(Long id, SourceType sourceType) {
        SyncRun run = mock(SyncRun.class);
        when(run.getId()).thenReturn(id);
        when(run.getSourceType()).thenReturn(sourceType);
        return run;
    }
}
