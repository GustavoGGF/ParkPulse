package com.parkpulse.repository;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para histórico de execuções de sincronização. */
public interface SyncRunRepository extends JpaRepository<SyncRun, Long> {

    /** Lista as 10 execuções de sincronização mais recentes. */
    List<SyncRun> findTop10ByOrderByStartedAtDesc();

    /** Lista execuções de uma fonte ordenadas da mais recente para a mais antiga. */
    List<SyncRun> findBySourceTypeOrderByStartedAtDesc(SourceType sourceType);

    /** Lista execuções filtradas pelo status atual. */
    List<SyncRun> findByStatus(SyncStatus status);
}
