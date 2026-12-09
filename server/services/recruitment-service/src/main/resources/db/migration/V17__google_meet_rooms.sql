-- Independent of the booking transaction: do not reference interview_slots with a foreign key.
-- A slot can be uncommitted/locked by the caller when this durable claim is written.
CREATE TABLE meet_room_provisions (
 slot_id UUID PRIMARY KEY,
 provider VARCHAR(16) NOT NULL CHECK (provider = 'google'),
 status VARCHAR(16) NOT NULL CHECK (status IN ('CREATING','READY','UNKNOWN','FAILED')),
 attempt_id UUID NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
 space_name VARCHAR(255),
 meet_url VARCHAR(2000),
 CHECK (status <> 'READY' OR (space_name IS NOT NULL AND meet_url IS NOT NULL))
);
