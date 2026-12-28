package com.parkpulse.integration.orchestration;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.observability.ParkPulseBusinessMetrics;
import com.parkpulse.service.SyncRunService;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Processador do Dead Letter Channel ({@code direct:sync-dlq}) que registra falhas isoladas por fonte no {@link SyncRun}.
 */
@Component
public class SyncDeadLetterProcessor implements Processor {

    private static final Logger log = LoggerFactory.getLogger(SyncDeadLetterProcessor.class);

    private final SyncRunService syncRunService;
    private final SyncSourceRegistry syncSourceRegistry;
    private final ParkPulseBusinessMetrics businessMetrics;

    public SyncDeadLetterProcessor(SyncRunService syncRunService, SyncSourceRegistry syncSourceRegistry) {
        this(syncRunService, syncSourceRegistry, null);
    }

    @Autowired
    public SyncDeadLetterProcessor(
            SyncRunService syncRunService,
            SyncSourceRegistry syncSourceRegistry,
            ParkPulseBusinessMetrics businessMetrics) {
        this.syncRunService = syncRunService;
        this.syncSourceRegistry = syncSourceRegistry;
        this.businessMetrics = businessMetrics;
    }

    /** Extrai a exceção e a fonte da falha no Exchange e persiste um {@link SyncRun} com erro. */
    @Override
    public void process(Exchange exchange) {
        Exception cause = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
        SourceType sourceType = resolveSourceType(exchange);
        String errorSummary = resolveErrorSummary(cause);

        log.error("Sync failure routed to DLQ for source {}: {}", sourceType, errorSummary, cause);
        if (businessMetrics != null) {
            businessMetrics.recordDlqFailure(sourceType);
        }

        Long existingRunId = exchange.getIn().getHeader(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, Long.class);
        if (existingRunId == null) {
            existingRunId = exchange.getProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, Long.class);
        }
        AtomicInteger processedCounter =
                exchange.getProperty(SyncOrchestratorRoute.PROP_PROCESSED_COUNT, AtomicInteger.class);
        int processedCount = processedCounter != null ? processedCounter.get() : 0;

        if (existingRunId != null) {
            syncRunService.finishRun(existingRunId, processedCount, 1, errorSummary);
        } else {
            SyncRun run = syncRunService.startRun(sourceType);
            syncRunService.finishRun(run.getId(), 0, 1, errorSummary);
        }
    }

    private SourceType resolveSourceType(Exchange exchange) {
        Object headerValue = exchange.getIn().getHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE);
        if (headerValue instanceof SourceType sourceType) {
            return sourceType;
        }
        if (headerValue instanceof String text && !text.isBlank()) {
            try {
                return SourceType.valueOf(text.trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {
                log.debug("Unknown ParkPulseSourceType header value: {}", text);
            }
        }
        Object body = exchange.getIn().getBody();
        if (body instanceof AssetSnapshot snapshot) {
            return snapshot.sourceType();
        }
        String failureEndpoint = exchange.getProperty(Exchange.FAILURE_ENDPOINT, String.class);
        return syncSourceRegistry.resolveSourceType(failureEndpoint).orElse(null);
    }

    private String resolveErrorSummary(Exception cause) {
        if (cause == null) {
            return "Unknown sync error";
        }
        if (cause.getMessage() != null && !cause.getMessage().isBlank()) {
            return cause.getMessage().trim();
        }
        return cause.getClass().getSimpleName();
    }
}
