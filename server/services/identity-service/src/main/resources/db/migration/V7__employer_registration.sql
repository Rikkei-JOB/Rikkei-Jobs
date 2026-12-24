-- Both login methods share the same review queue. Never send password_hash to a reviewer.
ALTER TABLE google_hr_requests ALTER COLUMN google_subject DROP NOT NULL;
ALTER TABLE google_hr_requests ADD COLUMN password_hash VARCHAR(100);
ALTER TABLE google_hr_requests ADD COLUMN company_email VARCHAR(255);
ALTER TABLE google_hr_requests ADD COLUMN company_phone VARCHAR(24);
ALTER TABLE google_hr_requests ADD COLUMN company_type VARCHAR(80);
ALTER TABLE google_hr_requests ADD COLUMN industry VARCHAR(100);
ALTER TABLE google_hr_requests ADD COLUMN address VARCHAR(255);
ALTER TABLE google_hr_requests ADD COLUMN website VARCHAR(255);
ALTER TABLE google_hr_requests ADD COLUMN gender VARCHAR(10);
ALTER TABLE google_hr_requests ADD COLUMN recruiter_phone VARCHAR(24);
