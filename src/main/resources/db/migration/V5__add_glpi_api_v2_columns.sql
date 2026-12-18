ALTER TABLE glpi_connector_config ADD COLUMN api_version VARCHAR(10) NOT NULL DEFAULT 'V1';
ALTER TABLE glpi_connector_config ADD COLUMN oauth_client_id VARCHAR(255);
ALTER TABLE glpi_connector_config ADD COLUMN oauth_client_secret_encrypted TEXT;
ALTER TABLE glpi_connector_config ADD COLUMN oauth_username VARCHAR(255);
ALTER TABLE glpi_connector_config ADD COLUMN oauth_password_encrypted TEXT;
ALTER TABLE glpi_connector_config ADD COLUMN oauth_scope VARCHAR(128) DEFAULT 'api';