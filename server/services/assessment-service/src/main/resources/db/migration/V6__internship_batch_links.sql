CREATE TABLE internship_batch_links (
 evaluation_batch_id UUID PRIMARY KEY,
 pm_batch_id VARCHAR(100) NOT NULL UNIQUE
);
CREATE INDEX idx_evaluations_internship_feedback ON evaluations(user_id,batch_id,status,context,submitted_at);

