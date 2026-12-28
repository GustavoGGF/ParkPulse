CREATE TABLE tls_config (
    id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    redirect_http BOOLEAN NOT NULL DEFAULT FALSE,
    https_public_port INTEGER NOT NULL DEFAULT 8443,
    certificate_pem TEXT,
    private_key_encrypted TEXT,
    subject_cn VARCHAR(255),
    issuer_cn VARCHAR(255),
    not_before TIMESTAMP WITH TIME ZONE,
    not_after TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
