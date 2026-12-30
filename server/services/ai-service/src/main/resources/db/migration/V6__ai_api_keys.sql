-- AI-05: API key của từng provider, quản trị nhập ở màn "Cấu hình AI".
-- key_encrypted: base64(nonce + AES-256-GCM), khoá mã hoá ở biến môi trường AI_KEY_ENCRYPTION_KEY.
CREATE TABLE ai_api_keys (
    provider      VARCHAR(20)              NOT NULL,
    key_encrypted TEXT                     NOT NULL,
    key_last4     VARCHAR(4)               NOT NULL,
    updated_by    UUID                     NOT NULL,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_ai_api_keys PRIMARY KEY (provider),
    CONSTRAINT ck_ai_api_keys_provider CHECK (provider IN ('OPENAI', 'GEMINI', 'CLAUDE'))
);
