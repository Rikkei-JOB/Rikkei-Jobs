-- DN-03: danh sách ứng viên HR quan tâm cho một JD.
-- Dùng chung cả công ty, không riêng từng HR: khoá duy nhất đặt trên (job_id, user_id), created_by chỉ để ghi lại
-- ai thêm. Một công ty thường có nhiều HR cùng tuyển một vị trí.
CREATE TABLE shortlists (
    id         UUID PRIMARY KEY,
    job_id     UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    user_id    UUID NOT NULL,
    note       VARCHAR(1000),
    created_by UUID NOT NULL,
    -- TIMESTAMP WITH TIME ZONE chứ không TIMESTAMPTZ: test của company chạy trên H2, nó không hiểu bí danh đó.
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    UNIQUE (job_id, user_id)
);
-- user_id và created_by không có khoá ngoại: người dùng thuộc identity-service.
CREATE INDEX ix_shortlists_job ON shortlists(job_id, created_at DESC);
