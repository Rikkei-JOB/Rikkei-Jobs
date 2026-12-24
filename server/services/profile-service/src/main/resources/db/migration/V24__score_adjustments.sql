-- DG-03 M2: điểm chỉnh tay của admin cho từng (ứng viên, kỹ năng).
-- Mỗi lần chỉnh là một dòng; removed_at IS NULL nghĩa là đang có hiệu lực.
-- user_id/admin_id không có FK vì thuộc identity-service.
CREATE TABLE score_adjustments (
    id         UUID PRIMARY KEY,
    user_id    UUID                     NOT NULL,
    skill_id   UUID                     NOT NULL REFERENCES skills (id),
    old_score  NUMERIC(20, 6),
    new_score  NUMERIC(20, 6)           NOT NULL,
    reason     VARCHAR(1000)            NOT NULL,
    admin_id   UUID                     NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    removed_at TIMESTAMP(6) WITH TIME ZONE,
    removed_by UUID,
    CONSTRAINT ck_score_adjustments_new CHECK (new_score BETWEEN 0 AND 100),
    CONSTRAINT ck_score_adjustments_old CHECK (old_score IS NULL OR old_score BETWEEN 0 AND 100),
    CONSTRAINT ck_score_adjustments_reason CHECK (LENGTH(TRIM(reason)) > 0)
);

CREATE INDEX idx_score_adjustments_user_skill_created ON score_adjustments (user_id, skill_id, created_at);
CREATE INDEX idx_score_adjustments_user ON score_adjustments (user_id);

-- Mở danh sách loại dữ liệu của change_logs để ghi nhật ký chỉnh tay.
ALTER TABLE change_logs DROP CONSTRAINT ck_change_logs_entity;
ALTER TABLE change_logs ADD CONSTRAINT ck_change_logs_entity CHECK (entity IN ('SKILL', 'SCORE_WEIGHT',
    'EVALUATION_TEMPLATE', 'PROFILE', 'EVIDENCE', 'DATA_REPORT', 'SCORE_ADJUSTMENT'));
