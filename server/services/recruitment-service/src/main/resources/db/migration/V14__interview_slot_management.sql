ALTER TABLE interview_rounds ADD COLUMN slot_mutation_id UUID;
ALTER TABLE interview_slots ADD COLUMN created_by UUID;
ALTER TABLE interview_slots ADD COLUMN cancelled_at TIMESTAMPTZ;
ALTER TABLE interview_slots ADD COLUMN cancelled_by UUID;
ALTER TABLE interview_slots ADD COLUMN cancel_reason VARCHAR(1000);
ALTER TABLE interview_slots ADD COLUMN replaced_by UUID REFERENCES interview_slots(id);
ALTER TABLE interview_schedules ADD COLUMN cancelled_by UUID;
ALTER TABLE interview_schedules ADD COLUMN cancel_reason VARCHAR(1000);
