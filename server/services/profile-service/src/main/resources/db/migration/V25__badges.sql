-- DG-03 M3: huy hiệu đã xác thực. badges là danh mục (quy tắc cấp lưu dạng JSON);
-- user_badges ghi mỗi lần cấp, revoked_at IS NULL nghĩa là huy hiệu đang có hiệu lực.
-- user_id không có FK vì thuộc identity-service.
CREATE TABLE badges (
    id   UUID PRIMARY KEY,
    code VARCHAR(50)  NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    icon VARCHAR(100),
    rule JSONB        NOT NULL
);

CREATE TABLE user_badges (
    id         UUID PRIMARY KEY,
    user_id    UUID                       NOT NULL,
    badge_id   UUID                       NOT NULL REFERENCES badges (id),
    granted_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT ck_user_badges_period CHECK (revoked_at IS NULL OR revoked_at >= granted_at)
);

CREATE INDEX idx_user_badges_user_badge ON user_badges (user_id, badge_id);
CREATE INDEX idx_user_badges_badge ON user_badges (badge_id);

-- Hai huy hiệu mẫu.
INSERT INTO badges (id, code, name, icon, rule) VALUES
    ('00000000-0000-0000-0002-000000000001', 'JAVA_PROFICIENT', 'Java Thành thạo', 'award',
     '{"type":"SKILL_SCORE","skillCode":"JAVA","minScore":85,"minSources":2}'),
    ('00000000-0000-0000-0002-000000000002', 'IOC_COMPLETED', 'Hoàn thành IOC', 'graduation-cap',
     '{"type":"INTERNSHIP_FINAL_SCORE","minScore":7}');
