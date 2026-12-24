-- DN-02 (M2): mỗi JD tuyển cho đúng một chi nhánh. Cột để NULL cho JD cũ (không backfill).
-- Chỉ dùng cú pháp chạy được trên cả PostgreSQL lẫn H2 MODE=PostgreSQL.

ALTER TABLE jobs ADD COLUMN branch_id UUID;

ALTER TABLE jobs ADD CONSTRAINT fk_jobs_branch FOREIGN KEY (branch_id) REFERENCES company_branch (id);

-- Lọc/đếm JD theo chi nhánh.
CREATE INDEX idx_jobs_branch ON jobs (branch_id);
