ALTER TABLE jobs ADD COLUMN preferred_batch VARCHAR(100);
ALTER TABLE jobs ADD COLUMN duration_weeks INTEGER;
ALTER TABLE jobs ADD CONSTRAINT ck_jobs_duration_weeks CHECK (duration_weeks IS NULL OR duration_weeks > 0);
