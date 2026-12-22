CREATE TABLE google_hr_requests (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    google_subject VARCHAR(255) NOT NULL UNIQUE,
    full_name VARCHAR(255) NOT NULL,
    company_name VARCHAR(255),
    status VARCHAR(10) NOT NULL CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by UUID,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    linked_user_id UUID,
    company_id UUID
);
CREATE INDEX ix_google_hr_requests_queue ON google_hr_requests(status, created_at);
-- Earlier Google links must go through the same review before further use.
INSERT INTO google_hr_requests(id,email,google_subject,full_name,status,linked_user_id,company_id)
SELECT id,email,google_subject,full_name,'PENDING',id,company_id
FROM users WHERE role='HR' AND google_subject IS NOT NULL;
UPDATE users SET session_version=session_version+1 WHERE role='HR' AND google_subject IS NOT NULL;
