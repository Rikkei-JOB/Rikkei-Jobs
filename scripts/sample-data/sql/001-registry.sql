CREATE SCHEMA IF NOT EXISTS sample_data;

CREATE TABLE IF NOT EXISTS sample_data.datasets (
  env text NOT NULL CHECK (env IN ('local','demo','ec2','staging')),
  scope_id text NOT NULL CHECK (scope_id <> ''),
  generation integer NOT NULL CHECK (generation >= 1),
  version text NOT NULL,
  seed text NOT NULL,
  anchor date NOT NULL,
  size text NOT NULL CHECK (size IN ('compact','full')),
  state text NOT NULL,
  error_code text CHECK (error_code ~ '^[A-Z][A-Z0-9_]{0,63}$'),
  PRIMARY KEY (env, scope_id, generation)
);

CREATE TABLE IF NOT EXISTS sample_data.entries (
  env text NOT NULL,
  scope_id text NOT NULL,
  generation integer NOT NULL,
  key text NOT NULL,
  kind text NOT NULL,
  group_name text NOT NULL CHECK (group_name IN ('shared','demo','testing','bulk')),
  real_id text NOT NULL CHECK (real_id <> ''),
  fingerprint text NOT NULL CHECK (fingerprint <> ''),
  version text NOT NULL,
  file text,
  PRIMARY KEY (env, scope_id, generation, key),
  UNIQUE (env, scope_id, generation, kind, real_id),
  FOREIGN KEY (env, scope_id, generation) REFERENCES sample_data.datasets
);

CREATE TABLE IF NOT EXISTS sample_data.edges (
  env text NOT NULL,
  scope_id text NOT NULL,
  generation integer NOT NULL,
  key text NOT NULL,
  depends_on text NOT NULL,
  ordinal integer NOT NULL,
  PRIMARY KEY (env, scope_id, generation, key, depends_on),
  FOREIGN KEY (env, scope_id, generation, key) REFERENCES sample_data.entries ON DELETE CASCADE,
  FOREIGN KEY (env, scope_id, generation, depends_on) REFERENCES sample_data.entries
);
CREATE INDEX IF NOT EXISTS edges_by_dependency
  ON sample_data.edges (env, scope_id, generation, depends_on);

CREATE TABLE IF NOT EXISTS sample_data.operations (
  env text NOT NULL,
  scope_id text NOT NULL,
  generation integer NOT NULL,
  operation_key text NOT NULL,
  version text NOT NULL,
  action text NOT NULL,
  key text NOT NULL,
  state text NOT NULL,
  receipt jsonb,
  error_code text CHECK (error_code ~ '^[A-Z][A-Z0-9_]{0,63}$'),
  PRIMARY KEY (env, scope_id, generation, operation_key),
  FOREIGN KEY (env, scope_id, generation) REFERENCES sample_data.datasets
);

-- A run may be reserved before a dataset exists in its own database.
CREATE TABLE IF NOT EXISTS sample_data.runs (
  env text NOT NULL,
  run_id uuid NOT NULL,
  generation integer NOT NULL CHECK (generation >= 1),
  owner text NOT NULL,
  request_id text NOT NULL,
  scenario text NOT NULL,
  version text NOT NULL,
  anchor date NOT NULL,
  state text NOT NULL,
  error_code text CHECK (error_code ~ '^[A-Z][A-Z0-9_]{0,63}$'),
  PRIMARY KEY (env, run_id, generation)
);

-- Only the executor creates these opaque attempt IDs. Keep the original
-- snapshot pointer after completion for scoped operator recovery.
CREATE TABLE IF NOT EXISTS sample_data.attempts (
  env text NOT NULL,
  scope_id text NOT NULL,
  generation integer NOT NULL,
  attempt_id uuid NOT NULL,
  input_digest text NOT NULL,
  backup jsonb,
  finished boolean NOT NULL DEFAULT false,
  PRIMARY KEY (env, scope_id, generation, attempt_id),
  FOREIGN KEY (env, scope_id, generation) REFERENCES sample_data.datasets
);
CREATE UNIQUE INDEX IF NOT EXISTS one_active_attempt
  ON sample_data.attempts (env, scope_id, generation) WHERE NOT finished;
