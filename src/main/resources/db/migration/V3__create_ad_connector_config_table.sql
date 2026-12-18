CREATE TABLE ad_connector_config (
    id BIGSERIAL PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ldap_url VARCHAR(255) NOT NULL,
    base_dn VARCHAR(255) NOT NULL,
    bind_dn VARCHAR(255) NOT NULL,
    bind_password_encrypted TEXT,
    search_filter VARCHAR(512) NOT NULL DEFAULT '(objectClass=computer)',
    connection_timeout_ms INTEGER NOT NULL DEFAULT 5000,
    read_timeout_ms INTEGER NOT NULL DEFAULT 15000,
    page_size INTEGER NOT NULL DEFAULT 500,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
