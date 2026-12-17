CREATE TABLE machines (
    id BIGSERIAL PRIMARY KEY,
    canonical_key VARCHAR(128) NOT NULL UNIQUE,
    hostname VARCHAR(128) NOT NULL,
    fqdn VARCHAR(255),
    serial_number VARCHAR(128),
    mac_address VARCHAR(64),
    inactivity_band VARCHAR(32) NOT NULL,
    first_seen_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_seen_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_machines_hostname ON machines (hostname);
CREATE INDEX idx_machines_fqdn ON machines (fqdn);
CREATE INDEX idx_machines_serial_number ON machines (serial_number);
CREATE INDEX idx_machines_mac_address ON machines (mac_address);
CREATE INDEX idx_machines_inactivity_band ON machines (inactivity_band);
CREATE INDEX idx_machines_last_seen_at ON machines (last_seen_at);

CREATE TABLE source_records (
    id BIGSERIAL PRIMARY KEY,
    machine_id BIGINT NOT NULL REFERENCES machines (id) ON DELETE CASCADE,
    source_type VARCHAR(32) NOT NULL,
    source_status VARCHAR(64),
    last_seen_at TIMESTAMP WITH TIME ZONE,
    raw_payload JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_source_records_machine_source UNIQUE (machine_id, source_type)
);

CREATE INDEX idx_source_records_source_type ON source_records (source_type);
CREATE INDEX idx_source_records_last_seen_at ON source_records (last_seen_at);

CREATE TABLE sync_runs (
    id BIGSERIAL PRIMARY KEY,
    source_type VARCHAR(32),
    status VARCHAR(32) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE,
    processed_count INTEGER NOT NULL DEFAULT 0,
    error_count INTEGER NOT NULL DEFAULT 0,
    error_summary TEXT
);

CREATE INDEX idx_sync_runs_started_at ON sync_runs (started_at);
CREATE INDEX idx_sync_runs_status ON sync_runs (status);
CREATE INDEX idx_sync_runs_source_type ON sync_runs (source_type);
