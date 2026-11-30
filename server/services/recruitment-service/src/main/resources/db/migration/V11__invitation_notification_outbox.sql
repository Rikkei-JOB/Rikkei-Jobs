-- DN-03: email lời mời. Bảng riêng theo đúng nếp của recruitment (mỗi họ thông báo một outbox), thay vì nới
-- NOT NULL trên hai bảng outbox mà UT-01/UT-02 đang dùng.
-- Chỉ lưu user_id: email người nhận tra từ identity-service lúc gửi, nên đổi email không làm thư đi sai chỗ.
CREATE TABLE recruitment.invitation_notification_outbox (
    id              UUID PRIMARY KEY,
    invitation_id   UUID NOT NULL UNIQUE REFERENCES recruitment.job_invitations(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL,
    status          VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','PROCESSING','SENT','FAILED')),
    attempts        INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    lease_until     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    sent_at         TIMESTAMPTZ
);
CREATE INDEX ix_invitation_outbox_due
    ON recruitment.invitation_notification_outbox(status, next_attempt_at, created_at);
