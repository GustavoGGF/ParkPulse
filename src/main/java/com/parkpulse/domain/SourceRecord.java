package com.parkpulse.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Registro da presença e do payload bruto de uma máquina em uma fonte externa. */
@Entity
@Table(name = "source_records")
public class SourceRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "machine_id", nullable = false)
    private Machine machine;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 32)
    private SourceType sourceType;

    @Column(name = "source_status", length = 64)
    private String sourceStatus;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_payload", nullable = false, columnDefinition = "jsonb")
    private String rawPayload;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SourceRecord() {
    }

    /** Cria um novo registro de presença da máquina em determinada fonte externa. */
    public SourceRecord(
            Machine machine,
            SourceType sourceType,
            String sourceStatus,
            Instant lastSeenAt,
            String rawPayload,
            Instant now) {
        this.machine = machine;
        this.sourceType = sourceType;
        this.sourceStatus = sourceStatus;
        this.lastSeenAt = lastSeenAt;
        this.rawPayload = rawPayload;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Atualiza o status, o último contato e o payload bruto coletado da fonte. */
    public void refreshSnapshot(String sourceStatus, Instant lastSeenAt, String rawPayload, Instant now) {
        this.sourceStatus = sourceStatus;
        this.lastSeenAt = lastSeenAt;
        this.rawPayload = rawPayload;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public Machine getMachine() {
        return machine;
    }

    public SourceType getSourceType() {
        return sourceType;
    }

    public String getSourceStatus() {
        return sourceStatus;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public String getRawPayload() {
        return rawPayload;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
