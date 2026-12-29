package com.parkpulse.repository;

import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Repositório JPA para registros de máquinas por fonte externa. */
public interface SourceRecordRepository extends JpaRepository<SourceRecord, Long> {

    /** Lista todos os registros de fontes já carregando a máquina associada (evita lazy loading). */
    @Query("SELECT sr FROM SourceRecord sr JOIN FETCH sr.machine")
    List<SourceRecord> findAllWithMachine();

    /** Lista todos os registros de fontes associados a uma máquina. */
    List<SourceRecord> findByMachineId(Long machineId);

    /** Busca o registro de uma máquina pela chave dinâmica da fonte. */
    Optional<SourceRecord> findByMachineIdAndSourceKey(Long machineId, String sourceKey);

    /** Lista todos os registros coletados de uma chave de fonte dinâmica. */
    List<SourceRecord> findBySourceKey(String sourceKey);

    /** Conta quantos registros foram coletados de uma chave de fonte dinâmica. */
    long countBySourceKey(String sourceKey);

    /** Remove todos os registros coletados de uma chave de fonte dinâmica. */
    long deleteBySourceKey(String sourceKey);

    /** Busca o registro de uma máquina em uma fonte nativa específica. */
    default Optional<SourceRecord> findByMachineIdAndSourceType(Long machineId, SourceType sourceType) {
        return sourceType == null ? Optional.empty() : findByMachineIdAndSourceKey(machineId, sourceType.name());
    }

    /** Lista todos os registros coletados de uma determinada fonte nativa. */
    default List<SourceRecord> findBySourceType(SourceType sourceType) {
        return sourceType == null ? List.of() : findBySourceKey(sourceType.name());
    }

    /** Conta quantos registros foram coletados de uma determinada fonte nativa. */
    default long countBySourceType(SourceType sourceType) {
        return sourceType == null ? 0L : countBySourceKey(sourceType.name());
    }
}
