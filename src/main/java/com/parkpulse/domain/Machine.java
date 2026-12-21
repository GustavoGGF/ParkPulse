package com.parkpulse.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Entidade canônica que representa uma máquina unificada no parque de TI. */
@Entity
@Table(name = "machines")
public class Machine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "canonical_key", nullable = false, unique = true, length = 128)
    private String canonicalKey;

    @Column(nullable = false, length = 128)
    private String hostname;

    @Column(length = 255)
    private String fqdn;

    @Column(name = "serial_number", length = 128)
    private String serialNumber;

    @Column(name = "mac_address", length = 64)
    private String macAddress;

    @Enumerated(EnumType.STRING)
    @Column(name = "inactivity_band", nullable = false, length = 32)
    private InactivityBand inactivityBand;

    @Column(name = "first_seen_at", nullable = false)
    private Instant firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Machine() {
    }

    /** Cria um novo registro de máquina com chave canônica e carimbo inicial de visualização. */
    public Machine(String canonicalKey, String hostname, InactivityBand inactivityBand, Instant seenAt) {
        this.canonicalKey = canonicalKey;
        this.hostname = hostname;
        this.inactivityBand = inactivityBand;
        this.firstSeenAt = seenAt;
        this.lastSeenAt = seenAt;
        this.createdAt = seenAt;
        this.updatedAt = seenAt;
    }

    /** Atualiza os identificadores primários (hostname e FQDN) quando provenientes da fonte principal (AD). */
    public void updatePrimaryIdentity(String hostname, String fqdn, Instant now) {
        if (hostname != null && !hostname.isBlank()) {
            this.hostname = hostname;
        }
        if (fqdn != null && !fqdn.isBlank()) {
            this.fqdn = fqdn;
        }
        this.updatedAt = now;
    }

    /** Atualiza os identificadores secundários usados em desempate e reconciliação. */
    public void updateSecondaryIdentifiers(String fqdn, String serialNumber, String macAddress, Instant now) {
        this.fqdn = fqdn;
        this.serialNumber = serialNumber;
        this.macAddress = macAddress;
        this.updatedAt = now;
    }

    /** Atualiza a faixa de inatividade consolidada e o timestamp da última visualização. */
    public void updateActivity(InactivityBand inactivityBand, Instant lastSeenAt, Instant now) {
        this.inactivityBand = inactivityBand;
        this.lastSeenAt = lastSeenAt;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getCanonicalKey() {
        return canonicalKey;
    }

    public String getHostname() {
        return hostname;
    }

    public String getFqdn() {
        return fqdn;
    }

    public String getSerialNumber() {
        return serialNumber;
    }

    public String getMacAddress() {
        return macAddress;
    }

    public InactivityBand getInactivityBand() {
        return inactivityBand;
    }

    public Instant getFirstSeenAt() {
        return firstSeenAt;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
