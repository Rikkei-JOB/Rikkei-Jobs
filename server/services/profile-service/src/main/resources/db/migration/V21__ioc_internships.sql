CREATE TABLE internships (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    batch_id VARCHAR(100) NOT NULL,
    batch_name VARCHAR(255),
    group_name VARCHAR(255),
    topic_name VARCHAR(255),
    topic_code VARCHAR(100),
    mentor_email VARCHAR(255),
    start_date DATE,
    end_date DATE,
    final_score NUMERIC(20,12),
    synced_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_internship_user_batch UNIQUE(user_id, batch_id),
    CONSTRAINT ck_internship_score CHECK(final_score IS NULL OR final_score BETWEEN 0 AND 10),
    CONSTRAINT ck_internship_dates CHECK(start_date IS NULL OR end_date IS NULL OR end_date >= start_date)
);
CREATE INDEX idx_internships_user ON internships(user_id, start_date);
CREATE TABLE internship_tasks (
    id UUID PRIMARY KEY,
    internship_id UUID NOT NULL REFERENCES internships(id) ON DELETE CASCADE,
    external_task_id VARCHAR(100) NOT NULL,
    title VARCHAR(255) NOT NULL,
    accepted_score NUMERIC(20,12),
    accepted_at TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT uq_internship_external_task UNIQUE(internship_id, external_task_id),
    CONSTRAINT ck_internship_task_score CHECK(accepted_score IS NULL OR accepted_score BETWEEN 0 AND 10)
);
ALTER TABLE portfolio_projects ADD COLUMN ioc_role_customized BOOLEAN NOT NULL DEFAULT FALSE;
-- Existing non-seed IOC presentations may already contain candidate-edited roles.
UPDATE portfolio_projects SET ioc_role_customized = TRUE
WHERE source = 'IOC' AND (internship_id <> '30000000-0000-0000-0000-000000000001'
    OR role IS NULL OR role <> 'Backend Developer');
INSERT INTO skill_mappings(id, source, source_code, skill_id, weight)
SELECT CAST(seed.id AS UUID), 'PM', 'JAVA_BACKEND', skill.id, 1.0
FROM (VALUES
    ('00000000-0000-0000-0002-000000000201', 'JAVA'),
    ('00000000-0000-0000-0002-000000000202', 'SPRING_BOOT'),
    ('00000000-0000-0000-0002-000000000203', 'SQL')
) AS seed(id, code)
JOIN skills skill ON skill.code = seed.code
WHERE NOT EXISTS (SELECT 1 FROM skill_mappings existing
    WHERE existing.source = 'PM' AND existing.source_code = 'JAVA_BACKEND' AND existing.skill_id = skill.id);
