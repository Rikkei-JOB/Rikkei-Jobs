-- Independent of the booking transaction: do not reference interview_slots with a foreign key.
-- A slot can be uncommitted/locked by the caller when this durable claim is written.
CREATE TABLE meet_room_provisions (
 slot_id UUID PRIMARY KEY,
 provider VARCHAR(16) NOT NULL CHECK (provider = 'google'),
 status VARCHAR(16) NOT NULL CHECK (status IN ('CREATING','READY','UNKNOWN','FAILED')),
 attempt_id UUID NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
 space_name VARCHAR(255) CHECK (space_name IS NULL OR space_name ~ '^spaces/[A-Za-z0-9_-]+$'),
 meet_url VARCHAR(2000) CHECK (meet_url IS NULL OR meet_url ~ '^https://meet[.]google[.]com/[a-z]{3}-[a-z]{4}-[a-z]{3}$'),
 CHECK (status <> 'READY' OR (space_name IS NOT NULL AND meet_url IS NOT NULL))
);
