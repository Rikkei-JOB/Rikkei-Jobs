-- Keep the current pointer and immutable inputs until its replacement has
-- passed verification. Pending inventory is also durable during provisioning.
ALTER TABLE sample_data.runs ADD COLUMN IF NOT EXISTS lifecycle jsonb,
  ADD COLUMN IF NOT EXISTS origin text;

CREATE OR REPLACE FUNCTION sample_data.protect_run_snapshot() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
  IF (NEW.env, NEW.run_id, NEW.owner, NEW.request_id, NEW.scenario,
      NEW.anchor, NEW.digest, NEW.release)
    IS DISTINCT FROM
     (OLD.env, OLD.run_id, OLD.owner, OLD.request_id, OLD.scenario,
      OLD.anchor, OLD.digest, OLD.release) THEN
    RAISE EXCEPTION 'IMMUTABLE_RUN';
  END IF;
  IF (NEW.version, NEW.snapshot, NEW.catalog_refs)
     IS DISTINCT FROM (OLD.version, OLD.snapshot, OLD.catalog_refs)
     AND NOT COALESCE(OLD.lifecycle->>'action'='update'
       AND OLD.lifecycle->>'phase'='verify' AND OLD.state='BUILDING'
       AND NEW.generation=OLD.generation+1 AND NEW.state='READY'
       AND NEW.snapshot=OLD.lifecycle->'target'->'snapshot'
       AND NEW.version=NEW.snapshot->>'version'
       AND NEW.catalog_refs=OLD.lifecycle->'target'->'references',false) THEN
    RAISE EXCEPTION 'IMMUTABLE_RUN';
  END IF;
  RETURN NEW;
END;
$$;

-- Completed operations retain a receipt after the resumable pointer clears.
CREATE TABLE IF NOT EXISTS sample_data.run_history (
  ordinal bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  env text NOT NULL, run_id uuid NOT NULL, generation integer NOT NULL,
  action text NOT NULL, phase text NOT NULL, state text NOT NULL,
  backup jsonb, recorded_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE OR REPLACE FUNCTION sample_data.record_run_phase() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
  IF coalesce(NEW.lifecycle,OLD.lifecycle) ? 'action' THEN
    INSERT INTO sample_data.run_history(env,run_id,generation,action,phase,state,backup)
      VALUES (NEW.env, NEW.run_id, NEW.generation,
        coalesce(NEW.lifecycle,OLD.lifecycle)->>'action',
        coalesce(NEW.lifecycle->>'phase','complete'), NEW.state,
        CASE WHEN NEW.lifecycle->>'phase'='retire' THEN NEW.lifecycle->'backup' END);
  END IF;
  RETURN NEW;
END;
$$;

CREATE OR REPLACE TRIGGER record_run_phase AFTER UPDATE OF lifecycle ON sample_data.runs
  FOR EACH ROW EXECUTE FUNCTION sample_data.record_run_phase();
