package com.parkpulse.integration.orchestration;

import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

/**
 * Trava em memória para garantir execução única (single-flight) da rota {@code direct:sync-all},
 * impedindo sobreposição entre disparos manuais e agendados.
 */
@Component
public class SyncExecutionGuard {

    private final AtomicBoolean running = new AtomicBoolean(false);

    /** Tenta adquirir a trava de execução; retorna {@code false} se já houver sincronização ativa. */
    public boolean tryAcquire() {
        return running.compareAndSet(false, true);
    }

    /** Libera a trava de execução ao término da sincronização ativa. */
    public void release() {
        running.set(false);
    }

    /** Indica se há uma execução de sincronização em andamento. */
    public boolean isRunning() {
        return running.get();
    }
}
