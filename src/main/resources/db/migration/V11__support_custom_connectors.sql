ALTER TABLE source_records ALTER COLUMN source_type TYPE VARCHAR(64);
ALTER TABLE sync_runs ALTER COLUMN source_type TYPE VARCHAR(64);

CREATE TABLE custom_connectors (
    id BIGSERIAL PRIMARY KEY,
    source_key VARCHAR(48) NOT NULL UNIQUE,
    display_name VARCHAR(120) NOT NULL,
    category VARCHAR(32) NOT NULL,
    description VARCHAR(500),
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    protocol VARCHAR(24) NOT NULL,
    auth_type VARCHAR(32) NOT NULL,
    external_url_template VARCHAR(500),
    connect_timeout_ms INTEGER NOT NULL DEFAULT 5000,
    read_timeout_ms INTEGER NOT NULL DEFAULT 15000,
    trust_all_certs BOOLEAN NOT NULL DEFAULT FALSE,
    protocol_config JSONB NOT NULL,
    auth_config JSONB NOT NULL,
    mapping_config JSONB NOT NULL,
    encrypted_secrets TEXT,
    alert_when_missing_in_connector BOOLEAN NOT NULL DEFAULT FALSE,
    alert_when_missing_in_ad BOOLEAN NOT NULL DEFAULT TRUE,
    alert_when_disabled_in_ad_active_here BOOLEAN NOT NULL DEFAULT TRUE,
    create_machine_if_not_found BOOLEAN NOT NULL DEFAULT TRUE,
    contribute_to_inactivity BOOLEAN NOT NULL DEFAULT TRUE,
    prune_stale_records BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_custom_connectors_enabled ON custom_connectors (enabled);
