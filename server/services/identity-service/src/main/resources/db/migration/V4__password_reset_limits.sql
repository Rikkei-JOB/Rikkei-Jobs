ALTER TABLE password_reset_tokens ADD COLUMN created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL;
CREATE INDEX idx_reset_user_created ON password_reset_tokens(user_id, created_at);
ALTER TABLE users ADD COLUMN session_version BIGINT DEFAULT 0 NOT NULL;
-- Existing tokens predate session revocation.
UPDATE users SET session_version = 1;
