-- One session per login. Only token hashes are stored.
CREATE TABLE login_sessions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    session_version BIGINT NOT NULL,
    role VARCHAR(32) NOT NULL,
    company_id UUID,
    web BOOLEAN NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    refresh_hash CHAR(64) NOT NULL,
    window_start TIMESTAMP WITH TIME ZONE NOT NULL,
    refresh_count INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX login_session_user ON login_sessions(user_id);
CREATE INDEX login_session_expiry ON login_sessions(expires_at);
CREATE TABLE spent_refresh_tokens (
    session_id UUID NOT NULL REFERENCES login_sessions(id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL,
    PRIMARY KEY(session_id, token_hash)
);
