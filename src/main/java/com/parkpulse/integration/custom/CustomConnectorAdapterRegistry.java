package com.parkpulse.integration.custom;

import com.parkpulse.domain.CustomConnectorProtocol;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Registro central de adapters de conectores customizados indexados por protocolo. */
@Component
public class CustomConnectorAdapterRegistry {

    private final Map<CustomConnectorProtocol, CustomConnectorAdapter> adapters;

    public CustomConnectorAdapterRegistry(List<CustomConnectorAdapter> adapterList) {
        Map<CustomConnectorProtocol, CustomConnectorAdapter> map = new EnumMap<>(CustomConnectorProtocol.class);
        if (adapterList != null) {
            for (CustomConnectorAdapter adapter : adapterList) {
                map.put(adapter.protocol(), adapter);
            }
        }
        this.adapters = Map.copyOf(map);
    }

    /** Obtém o adapter correspondente ao protocolo informado. */
    public CustomConnectorAdapter getAdapter(CustomConnectorProtocol protocol) {
        CustomConnectorAdapter adapter = adapters.get(protocol);
        if (adapter == null) {
            throw new IllegalArgumentException("No adapter registered for protocol: " + protocol);
        }
        return adapter;
    }
}
