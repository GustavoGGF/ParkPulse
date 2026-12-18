CREATE TABLE dns_connector_config (
    id BIGSERIAL PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    server VARCHAR(255) NOT NULL,
    port INTEGER NOT NULL DEFAULT 53,
    default_zone VARCHAR(255),
    reverse_subnets TEXT,
    timeout_ms INTEGER NOT NULL DEFAULT 3000,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
