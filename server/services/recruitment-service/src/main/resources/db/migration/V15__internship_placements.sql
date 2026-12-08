CREATE TABLE internship_placements (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL,
    user_id UUID NOT NULL,
    application_id UUID NOT NULL REFERENCES applications(id),
    batch_id VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PLACED','CANCELLED')),
    placed_by UUID NOT NULL,
    placed_at TIMESTAMPTZ NOT NULL,
    cancelled_by UUID,
    cancelled_at TIMESTAMPTZ,
    CONSTRAINT ck_placement_cancellation CHECK (
        (status='PLACED' AND cancelled_by IS NULL AND cancelled_at IS NULL) OR
        (status='CANCELLED' AND cancelled_by IS NOT NULL AND cancelled_at IS NOT NULL))
);
CREATE UNIQUE INDEX uq_placement_active_user ON internship_placements(user_id) WHERE status='PLACED';
CREATE INDEX idx_placement_job ON internship_placements(job_id,status);
