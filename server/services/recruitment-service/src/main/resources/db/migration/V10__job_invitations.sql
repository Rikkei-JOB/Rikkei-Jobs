-- DN-03: HR mời ứng viên công khai hồ sơ ứng tuyển vào một JD.
-- Giống applications, bảng này lưu ảnh chụp tên công ty / tiêu đề JD / cấp độ / hạn nộp tại lúc mời:
-- ứng viên phải đọc được lời mời mà không cần gọi sang company-service, và nội dung không đổi sau lưng họ.
CREATE TABLE recruitment.job_invitations (
    id             UUID PRIMARY KEY,
    job_id         UUID NOT NULL,
    user_id        UUID NOT NULL,
    company_id     UUID NOT NULL,
    company_name   VARCHAR(500) NOT NULL,
    job_title      VARCHAR(500) NOT NULL,
    job_level      VARCHAR(20),
    job_deadline   DATE,
    message        VARCHAR(500) NOT NULL,
    -- INTEGER chứ không SMALLINT: điểm khớp đi khắp DTO và phép so sánh dưới dạng int, hai byte tiết kiệm được
    -- không đáng để kiểu short lan ra cả tầng ứng dụng.
    match_score    INTEGER NOT NULL CHECK (match_score BETWEEN 0 AND 100),
    status         VARCHAR(20) NOT NULL CHECK (status IN ('SENT','APPLIED','DECLINED')),
    invited_by     UUID NOT NULL,
    application_id UUID REFERENCES recruitment.applications(id),
    created_at     TIMESTAMPTZ NOT NULL,
    responded_at   TIMESTAMPTZ,
    -- Một cặp (JD, ứng viên) chỉ có đúng một lời mời, vĩnh viễn: từ chối ở một JD là từ chối hẳn JD đó.
    UNIQUE (job_id, user_id)
);
CREATE INDEX ix_invitations_user_created ON recruitment.job_invitations(user_id, created_at DESC, id DESC);
CREATE INDEX ix_invitations_job_status ON recruitment.job_invitations(job_id, status);
CREATE INDEX ix_invitations_company_user ON recruitment.job_invitations(company_id, user_id, created_at DESC);

-- Ứng viên chặn hẳn một công ty. HR không bao giờ biết mình bị chặn.
CREATE TABLE recruitment.invitation_blocks (
    user_id    UUID NOT NULL,
    company_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, company_id)
);

-- Tạm nghỉ nhận lời mời, tự hết hạn. Không có cờ tắt hẳn: tắt hẳn là gỡ công khai hồ sơ ở HS-05.
CREATE TABLE recruitment.invitation_prefs (
    user_id      UUID PRIMARY KEY,
    paused_until TIMESTAMPTZ,
    updated_at   TIMESTAMPTZ NOT NULL
);

-- Không có dòng nào nghĩa là nhận mọi cấp độ.
CREATE TABLE recruitment.invitation_pref_levels (
    user_id UUID NOT NULL REFERENCES recruitment.invitation_prefs(user_id) ON DELETE CASCADE,
    level   VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, level)
);

-- Lời mời chưa có đơn nào, nên thông báo phải trỏ được sang lời mời thay vì sang đơn.
ALTER TABLE recruitment.candidate_notifications ALTER COLUMN application_id DROP NOT NULL;
ALTER TABLE recruitment.candidate_notifications
    ADD COLUMN invitation_id UUID REFERENCES recruitment.job_invitations(id) ON DELETE CASCADE;
ALTER TABLE recruitment.candidate_notifications ADD CONSTRAINT ck_notification_target
    CHECK (application_id IS NOT NULL OR invitation_id IS NOT NULL);
