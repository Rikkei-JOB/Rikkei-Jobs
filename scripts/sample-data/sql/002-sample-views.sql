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

-- Only an explicit CV -> profile -> candidate chain in one generation can be rendered.
CREATE OR REPLACE VIEW sample_data.profile_delivery AS
  SELECT DISTINCT u.real_id AS owner_id, c.real_id AS cv_id
    FROM sample_data.entries c
    JOIN sample_data.edges cp USING (env,scope_id,generation,key)
    JOIN sample_data.entries p ON (p.env,p.scope_id,p.generation,p.key) =
        (cp.env,cp.scope_id,cp.generation,cp.depends_on)
    JOIN sample_data.edges pu ON (pu.env,pu.scope_id,pu.generation,pu.key) =
        (p.env,p.scope_id,p.generation,p.key)
    JOIN sample_data.entries u ON (u.env,u.scope_id,u.generation,u.key) =
        (pu.env,pu.scope_id,pu.generation,pu.depends_on)
   WHERE c.kind='cv' AND p.kind='profile' AND u.kind='candidate' AND p.real_id=u.real_id;
