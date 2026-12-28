package com.parkpulse.repository;

import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para registros de máquinas por fonte externa. */
public interface SourceRecordRepository extends JpaRepository<SourceRecord, Long> {

    /** Lista todos os registros de fontes associados a uma máquina. */
    List<SourceRecord> findByMachineId(Long machineId);

    /** Busca o registro de uma máquina em uma fonte específica. */
    Optional<SourceRecord> findByMachineIdAndSourceType(Long machineId, SourceType sourceType);

    /** Lista todos os registros coletados de uma determinada fonte. */
    List<SourceRecord> findBySourceType(SourceType sourceType);

    /** Conta quantos registros foram coletados de uma determinada fonte. */
    long countBySourceType(SourceType sourceType);
}
