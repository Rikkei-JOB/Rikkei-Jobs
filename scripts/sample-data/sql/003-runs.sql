-- One current generation per run. Generation-specific inventory is replaced
-- only when the lifecycle controller advances the generation.
CREATE UNIQUE INDEX IF NOT EXISTS run_request ON sample_data.runs (env, owner, request_id);
CREATE UNIQUE INDEX IF NOT EXISTS current_run ON sample_data.runs (env, run_id);
ALTER TABLE sample_data.runs
  ADD COLUMN IF NOT EXISTS digest text NOT NULL CHECK (digest ~ '^[0-9a-f]{64}$'),
  ADD COLUMN IF NOT EXISTS snapshot jsonb NOT NULL,
  ADD COLUMN IF NOT EXISTS release jsonb NOT NULL,
  ADD COLUMN IF NOT EXISTS catalog_refs jsonb NOT NULL,
  ADD COLUMN IF NOT EXISTS resources jsonb NOT NULL DEFAULT '[]'::jsonb;

CREATE OR REPLACE FUNCTION sample_data.protect_run_snapshot() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
  IF (NEW.env, NEW.run_id, NEW.owner, NEW.request_id, NEW.scenario, NEW.version,
      NEW.anchor, NEW.digest, NEW.snapshot, NEW.release, NEW.catalog_refs)
    IS DISTINCT FROM
     (OLD.env, OLD.run_id, OLD.owner, OLD.request_id, OLD.scenario, OLD.version,
      OLD.anchor, OLD.digest, OLD.snapshot, OLD.release, OLD.catalog_refs) THEN
    RAISE EXCEPTION 'IMMUTABLE_RUN';
  END IF;
  RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER protect_run_snapshot BEFORE UPDATE ON sample_data.runs
  FOR EACH ROW EXECUTE FUNCTION sample_data.protect_run_snapshot();
