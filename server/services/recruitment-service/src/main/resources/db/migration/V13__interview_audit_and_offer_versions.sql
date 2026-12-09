ALTER TABLE interview_rounds DROP CONSTRAINT interview_rounds_result_check;
ALTER TABLE interview_rounds ADD CONSTRAINT interview_rounds_result_check CHECK (result IN ('PENDING','PASS','FAIL','NO_SHOW'));
ALTER TABLE interview_round_revisions DROP CONSTRAINT interview_round_revisions_old_result_check;
ALTER TABLE interview_round_revisions DROP CONSTRAINT interview_round_revisions_new_result_check;
ALTER TABLE interview_round_revisions ADD CONSTRAINT interview_round_revisions_old_result_check CHECK (old_result IN ('PENDING','PASS','FAIL','NO_SHOW'));
ALTER TABLE interview_round_revisions ADD CONSTRAINT interview_round_revisions_new_result_check CHECK (new_result IN ('PENDING','PASS','FAIL','NO_SHOW'));
ALTER TABLE interview_round_revisions ADD COLUMN reason VARCHAR(1000);

ALTER TABLE offers DROP CONSTRAINT offers_application_id_key;
ALTER TABLE offers DROP CONSTRAINT offers_status_check;
ALTER TABLE offers DROP CONSTRAINT ck_offer_response;
ALTER TABLE offers ADD COLUMN version INTEGER NOT NULL DEFAULT 1 CHECK (version > 0);
ALTER TABLE offers ADD COLUMN revoked_at TIMESTAMPTZ;
ALTER TABLE offers ADD COLUMN revoked_by UUID;
ALTER TABLE offers ADD COLUMN revoke_reason VARCHAR(1000);
ALTER TABLE offers ADD COLUMN sent_history_id UUID UNIQUE REFERENCES application_status_history(id);
ALTER TABLE offers ADD CONSTRAINT uq_offer_version UNIQUE(application_id,version);
CREATE UNIQUE INDEX uq_offer_not_revoked ON offers(application_id) WHERE status <> 'REVOKED';
ALTER TABLE offers ADD CONSTRAINT offers_status_check CHECK (status IN ('SENT','ACCEPTED','DECLINED','EXPIRED','REVOKED'));
ALTER TABLE offers ADD CONSTRAINT ck_offer_response CHECK (
 (status IN ('SENT','EXPIRED','REVOKED') AND responded_at IS NULL AND decline_reason IS NULL) OR
 (status='ACCEPTED' AND responded_at IS NOT NULL AND decline_reason IS NULL) OR
 (status='DECLINED' AND responded_at IS NOT NULL AND decline_reason IS NOT NULL AND length(trim(decline_reason)) > 0)
);
ALTER TABLE offers ADD CONSTRAINT ck_offer_revocation CHECK (
 (status='REVOKED' AND revoked_at IS NOT NULL AND revoked_by IS NOT NULL AND revoke_reason IS NOT NULL AND length(trim(revoke_reason)) > 0) OR
 (status<>'REVOKED' AND revoked_at IS NULL AND revoked_by IS NULL AND revoke_reason IS NULL)
);
UPDATE offers o SET sent_history_id=(SELECT h.id FROM application_status_history h WHERE h.application_id=o.application_id AND h.to_status='OFFER' ORDER BY h.created_at DESC,h.id DESC LIMIT 1);
