CREATE TABLE google_oauth_settings (
 id INTEGER PRIMARY KEY CHECK(id=1),enabled BOOLEAN NOT NULL DEFAULT FALSE,client_id VARCHAR(255),secret_cipher TEXT,
 revision BIGINT NOT NULL DEFAULT 0,credential_generation BIGINT NOT NULL DEFAULT 0,
 updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),updated_by UUID
);
INSERT INTO google_oauth_settings(id) VALUES(1);
CREATE TABLE company_google_connections (
 company_id UUID PRIMARY KEY,connection_id UUID NOT NULL UNIQUE,google_sub VARCHAR(255),email VARCHAR(320),refresh_cipher TEXT,
 status VARCHAR(32) NOT NULL CHECK(status IN ('CONNECTED','DISCONNECTED','RECONNECT_REQUIRED')),
 version BIGINT NOT NULL DEFAULT 0,config_generation BIGINT NOT NULL,connected_at TIMESTAMPTZ,updated_at TIMESTAMPTZ NOT NULL,
 CHECK(status <> 'CONNECTED' OR (google_sub IS NOT NULL AND email IS NOT NULL AND refresh_cipher IS NOT NULL))
);
CREATE UNIQUE INDEX uq_company_google_subject ON company_google_connections(google_sub) WHERE status IN ('CONNECTED','RECONNECT_REQUIRED');
CREATE TABLE google_oauth_attempts (
 state_hash CHAR(64) PRIMARY KEY,actor_id UUID NOT NULL,company_id UUID NOT NULL,expected_version BIGINT NOT NULL,
 config_revision BIGINT NOT NULL,config_generation BIGINT NOT NULL,verifier_cipher TEXT NOT NULL,
 status VARCHAR(16) NOT NULL CHECK(status IN ('PENDING','EXCHANGING','SUCCEEDED','FAILED')),
 expires_at TIMESTAMPTZ NOT NULL,created_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE google_oauth_audit (
 id UUID PRIMARY KEY,actor_id UUID,company_id UUID,event VARCHAR(40) NOT NULL,version BIGINT NOT NULL,created_at TIMESTAMPTZ NOT NULL
);
ALTER TABLE meet_room_provisions ADD COLUMN company_id UUID,ADD COLUMN connection_id UUID,
 ADD COLUMN config_generation BIGINT,ADD COLUMN google_sub VARCHAR(255),ADD COLUMN legacy_unassigned BOOLEAN NOT NULL DEFAULT TRUE;
