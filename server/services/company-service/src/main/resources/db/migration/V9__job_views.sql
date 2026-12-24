-- DN-04 / UT-05: mỗi lượt xem chi tiết một JD trên trang việc làm.
-- user_id không có khoá ngoại vì người dùng thuộc identity-service (không khoá ngoại chéo schema);
-- user_id NULL nghĩa là khách chưa đăng nhập.
-- TIMESTAMP WITH TIME ZONE chứ không TIMESTAMPTZ: test của company chạy trên H2, nó không hiểu bí danh đó.
CREATE TABLE job_views (
    id        UUID PRIMARY KEY,
    job_id    UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    user_id   UUID,
    viewed_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_job_views_job_viewed ON job_views (job_id, viewed_at);
