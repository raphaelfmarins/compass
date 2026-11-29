-- One data key per company for manager history, wrapped by the KMS key (envelope encryption); never stored in clear.
CREATE TABLE company_data_key (
    company_id  text PRIMARY KEY,
    wrapped_key bytea       NOT NULL,
    created_at  timestamptz NOT NULL
);

-- A manager's situation. Title, context and the placeholder map for names are encrypted (bytea); the owner is an
-- opaque hash of company and email. Plain columns hold only what lists, filters and retention need.
CREATE TABLE manager_situation (
    id               uuid PRIMARY KEY,
    company_id       text        NOT NULL,
    owner_hash       text        NOT NULL,
    title            bytea       NOT NULL,
    context          bytea       NOT NULL,
    names            bytea       NOT NULL,
    pinned           boolean     NOT NULL,
    status           text        NOT NULL,
    outcome          text,
    route            text,
    category         text,
    created_at       timestamptz NOT NULL,
    last_activity_at timestamptz NOT NULL
);
CREATE INDEX manager_situation_owner_idx ON manager_situation (company_id, owner_hash);
CREATE INDEX manager_situation_activity_idx ON manager_situation (last_activity_at);

-- Messages of a situation, encrypted, names replaced by placeholders.
CREATE TABLE situation_message (
    id           uuid PRIMARY KEY,
    situation_id uuid        NOT NULL REFERENCES manager_situation (id) ON DELETE CASCADE,
    company_id   text        NOT NULL,
    position     int         NOT NULL,
    role         text        NOT NULL,
    content      bytea       NOT NULL,
    rating       text,
    reported     boolean     NOT NULL,
    created_at   timestamptz NOT NULL,
    UNIQUE (situation_id, position)
);

-- Rules kept or set at publish are retrieved like file rules (policy_rule.embedding exists since V1).
ALTER TABLE policy_version_rule ADD COLUMN embedding vector(1024);
CREATE INDEX policy_rule_id_idx ON policy_rule (id);
CREATE INDEX policy_version_rule_id_idx ON policy_version_rule (id);
