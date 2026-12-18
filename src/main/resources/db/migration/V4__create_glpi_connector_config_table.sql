CREATE TABLE glpi_connector_config (
    id BIGSERIAL PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    base_url VARCHAR(512) NOT NULL,
    app_token_encrypted TEXT,
    user_token_encrypted TEXT,
    page_size INTEGER NOT NULL DEFAULT 200,
    connect_timeout_ms INTEGER NOT NULL DEFAULT 5000,
    read_timeout_ms INTEGER NOT NULL DEFAULT 15000,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);