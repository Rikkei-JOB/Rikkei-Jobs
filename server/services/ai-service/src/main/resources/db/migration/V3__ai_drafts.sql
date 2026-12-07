-- AI-02: mọi bản nháp AI viết cho CV. CV nằm ở profile-service nên không có khoá ngoại.
-- input_snapshot: dữ kiện hồ sơ (đã che dữ liệu cá nhân) gửi cho mô hình; warnings: chi tiết trong output không có trong dữ kiện đó.
CREATE TABLE ai_drafts (
    id             UUID                     NOT NULL,
    user_id        UUID                     NOT NULL,
    cv_id          UUID                     NOT NULL,
    section        VARCHAR(10)              NOT NULL,
    project_id     UUID,
    target_job_id  UUID,
    input_snapshot JSONB                    NOT NULL,
    output         TEXT                     NOT NULL,
    warnings       JSONB                    NOT NULL,
    status         VARCHAR(10)              NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_ai_drafts PRIMARY KEY (id),
    CONSTRAINT ck_ai_drafts_section CHECK (section IN ('SUMMARY', 'PROJECT')),
    CONSTRAINT ck_ai_drafts_project CHECK ((section = 'PROJECT') = (project_id IS NOT NULL)),
    CONSTRAINT ck_ai_drafts_status CHECK (status IN ('DRAFT', 'ACCEPTED', 'DISCARDED'))
);
CREATE INDEX ix_ai_drafts_cv ON ai_drafts (cv_id, user_id, created_at);
