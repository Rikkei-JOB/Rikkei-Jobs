ALTER TABLE internship_batch_links ADD COLUMN template_id UUID REFERENCES evaluation_templates(id);

ALTER TABLE evaluations ADD COLUMN internship_batch_key UUID;
UPDATE evaluations SET internship_batch_key = batch_id WHERE context = 'INTERNSHIP';
ALTER TABLE evaluations ADD CONSTRAINT ck_evaluation_internship_batch CHECK (
    (context = 'INTERNSHIP' AND batch_id IS NOT NULL AND internship_batch_key IS NOT NULL AND internship_batch_key = batch_id)
    OR ((context <> 'INTERNSHIP' OR batch_id IS NULL) AND internship_batch_key IS NULL)
);
ALTER TABLE evaluations ADD CONSTRAINT ux_evaluation_internship_mentor
    UNIQUE (user_id, internship_batch_key, mentor_id);

CREATE TABLE evaluation_links (
    id UUID PRIMARY KEY,
    token_hash CHAR(64) NOT NULL UNIQUE,
    mentor_email VARCHAR(255) NOT NULL,
    user_id UUID NOT NULL,
    batch_id UUID NOT NULL REFERENCES internship_batch_links(evaluation_batch_id),
    evaluation_id UUID REFERENCES evaluations(id),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE,
    revoked_at TIMESTAMP WITH TIME ZONE,
    current_slot SMALLINT DEFAULT 1,
    CONSTRAINT ux_evaluation_links_current UNIQUE (mentor_email, user_id, batch_id, current_slot),
    CONSTRAINT ck_evaluation_links_current CHECK (
        (revoked_at IS NULL AND current_slot IS NOT NULL AND current_slot = 1)
        OR (revoked_at IS NOT NULL AND current_slot IS NULL)
    )
);
