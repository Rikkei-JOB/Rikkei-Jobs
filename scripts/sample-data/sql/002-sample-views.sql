-- DISTINCT makes these projections non-updatable. Keep keys, credentials,
-- receipts and fingerprints private. Consumers only need SELECT on their view.
-- Encode the complete owner tuple so generations/scopes cannot be mixed.
CREATE OR REPLACE VIEW sample_data.identity_delivery AS
  SELECT DISTINCT kind, real_id, json_build_array(env, scope_id, generation)::text AS dataset
    FROM sample_data.entries
   WHERE kind IN ('candidate', 'mentor', 'staff', 'hr', 'company');

CREATE OR REPLACE VIEW sample_data.recruitment_delivery AS
  SELECT DISTINCT kind, real_id, json_build_array(env, scope_id, generation)::text AS dataset
    FROM sample_data.entries
   WHERE kind IN ('candidate', 'mentor', 'staff', 'hr', 'company', 'job', 'application', 'interview');

CREATE OR REPLACE VIEW sample_data.ai_delivery AS
  SELECT DISTINCT real_id
    FROM sample_data.entries
   WHERE kind IN ('candidate', 'mentor', 'staff', 'hr');
