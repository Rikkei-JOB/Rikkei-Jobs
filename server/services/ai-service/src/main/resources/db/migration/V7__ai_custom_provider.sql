-- AI-05: quản trị tự gõ nhà cung cấp và địa chỉ API. Chỉ có một cấu hình nên API key nằm ngay trong ai_config.
-- provider: dạng API, suy ra từ base_url. CUSTOM là hãng tương thích OpenAI. key_encrypted: xem V6.
ALTER TABLE ai_config DROP CONSTRAINT ck_ai_config_provider;
ALTER TABLE ai_config ADD CONSTRAINT ck_ai_config_provider CHECK (provider IN ('OPENAI', 'GEMINI', 'CLAUDE', 'CUSTOM', 'MOCK'));
ALTER TABLE ai_config ADD COLUMN provider_name VARCHAR(60);
ALTER TABLE ai_config ADD COLUMN base_url VARCHAR(300);
ALTER TABLE ai_config ADD COLUMN key_encrypted TEXT;
ALTER TABLE ai_config ADD COLUMN key_last4 VARCHAR(4);

UPDATE ai_config SET
    provider_name = CASE provider WHEN 'OPENAI' THEN 'OpenAI' WHEN 'GEMINI' THEN 'Gemini' WHEN 'CLAUDE' THEN 'Claude' ELSE 'Mock' END,
    base_url = CASE provider WHEN 'OPENAI' THEN 'https://api.openai.com/v1'
        WHEN 'GEMINI' THEN 'https://generativelanguage.googleapis.com/v1beta'
        WHEN 'CLAUDE' THEN 'https://api.anthropic.com/v1' END,
    key_encrypted = (SELECT k.key_encrypted FROM ai_api_keys k WHERE k.provider = ai_config.provider),
    key_last4 = (SELECT k.key_last4 FROM ai_api_keys k WHERE k.provider = ai_config.provider);
ALTER TABLE ai_config ALTER COLUMN provider_name SET NOT NULL;
DROP TABLE ai_api_keys;

-- Nhật ký ghi tên nhà cung cấp do quản trị đặt.
ALTER TABLE ai_logs ALTER COLUMN provider TYPE VARCHAR(60);
