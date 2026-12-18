CREATE TABLE meshcentral_connector_config (
    id BIGSERIAL PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    url VARCHAR(512) NOT NULL,
    auth_token_encrypted TEXT,
    username VARCHAR(255),
    password_encrypted TEXT,
    connect_timeout_ms INTEGER NOT NULL DEFAULT 5000,
    read_timeout_ms INTEGER NOT NULL DEFAULT 15000,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
