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

    /** Lista execuções de uma chave de fonte dinâmica ordenadas da mais recente para a mais antiga. */
    List<SyncRun> findBySourceKeyOrderByStartedAtDesc(String sourceKey);

    /** Lista execuções de uma fonte nativa ordenadas da mais recente para a mais antiga. */
    default List<SyncRun> findBySourceTypeOrderByStartedAtDesc(SourceType sourceType) {
        return sourceType == null ? List.of() : findBySourceKeyOrderByStartedAtDesc(sourceType.name());
    }

    /** Lista execuções filtradas pelo status atual. */
    List<SyncRun> findByStatus(SyncStatus status);
}
