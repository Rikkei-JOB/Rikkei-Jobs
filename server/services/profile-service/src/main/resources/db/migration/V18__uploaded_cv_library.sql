ALTER TABLE uploaded_files ADD COLUMN cv_name VARCHAR(255);
ALTER TABLE uploaded_files ADD CONSTRAINT ck_uploaded_cv_pdf CHECK (cv_name IS NULL OR content_type = 'application/pdf');
CREATE INDEX idx_uploaded_cv_library ON uploaded_files(user_id, created_at DESC, id DESC);
