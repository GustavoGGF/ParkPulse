package com.parkpulse.service;

import com.parkpulse.domain.Machine;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.integration.normalization.IdentityNormalizer;
import com.parkpulse.repository.MachineRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Resolve a identidade canônica de máquinas a partir de chaves primárias e secundárias. */
@Component
public class MachineMatcher {

    private final MachineRepository machineRepository;

    public MachineMatcher(MachineRepository machineRepository) {
        this.machineRepository = machineRepository;
    }

    /** Busca uma máquina existente por hostname normalizado e desempates secundários. */
    public Optional<Machine> findMatch(AssetSnapshot snapshot) {
        if (snapshot.normalizedHostname() != null) {
            Optional<Machine> byKey = machineRepository.findByCanonicalKeyIgnoreCase(snapshot.normalizedHostname());
            if (byKey.isPresent()) {
                return byKey;
            }
            Optional<Machine> byHostname = machineRepository.findByHostnameIgnoreCase(snapshot.normalizedHostname());
            if (byHostname.isPresent()) {
                return byHostname;
            }
        }
        if (snapshot.fqdn() != null) {
            Optional<Machine> byFqdn = machineRepository.findByFqdnIgnoreCase(snapshot.fqdn());
            if (byFqdn.isPresent()) {
                return byFqdn;
            }
        }
        if (snapshot.serialNumber() != null) {
            Optional<Machine> bySerial = machineRepository.findBySerialNumberIgnoreCase(snapshot.serialNumber());
            if (bySerial.isPresent()) {
                return bySerial;
            }
        }
        if (snapshot.macAddress() != null) {
            return machineRepository.findByMacAddressIgnoreCase(snapshot.macAddress());
        }
        return Optional.empty();
    }

    /** Determina a chave canônica única para criação de uma nova máquina. */
    public String resolveCanonicalKey(AssetSnapshot snapshot) {
        if (snapshot.normalizedHostname() != null) {
            return snapshot.normalizedHostname();
        }
        String fromFqdn = IdentityNormalizer.normalizeHostname(snapshot.fqdn());
        if (fromFqdn != null) {
            return fromFqdn;
        }
        if (snapshot.serialNumber() != null) {
            return "SERIAL:" + snapshot.serialNumber();
        }
        if (snapshot.macAddress() != null) {
            return "MAC:" + snapshot.macAddress();
        }
        throw new IllegalArgumentException("AssetSnapshot must contain at least one machine identifier");
    }
}
