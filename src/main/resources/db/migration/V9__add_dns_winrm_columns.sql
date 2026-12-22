ALTER TABLE dns_connector_config ADD COLUMN winrm_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE dns_connector_config ADD COLUMN winrm_port INTEGER NOT NULL DEFAULT 5986;
ALTER TABLE dns_connector_config ADD COLUMN winrm_use_https BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE dns_connector_config ADD COLUMN winrm_username VARCHAR(255);
ALTER TABLE dns_connector_config ADD COLUMN winrm_password VARCHAR(255);
ALTER TABLE dns_connector_config ADD COLUMN winrm_trust_all_certs BOOLEAN NOT NULL DEFAULT TRUE;
