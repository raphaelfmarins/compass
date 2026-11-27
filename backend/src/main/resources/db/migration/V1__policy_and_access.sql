CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE policy_version (
    id         uuid PRIMARY KEY,
    company_id text        NOT NULL,
    number     int         NOT NULL,
    status     text        NOT NULL,
    created_at timestamptz NOT NULL,
    is_current boolean     NOT NULL,
    published_at timestamptz,
    published_by text,
    UNIQUE (company_id, number)
);

-- An uploaded original file; the same upload can belong to several versions.
CREATE TABLE policy_file (
    id          uuid PRIMARY KEY,
    company_id  text        NOT NULL,
    name        text        NOT NULL,
    size_bytes  bigint      NOT NULL,
    uploaded_at timestamptz NOT NULL,
    status      text        NOT NULL,
    progress    int         NOT NULL,
    error       text
);
CREATE INDEX policy_file_company_idx ON policy_file (company_id);

CREATE TABLE policy_version_file (
    version_id uuid NOT NULL REFERENCES policy_version (id) ON DELETE CASCADE,
    position   int  NOT NULL,
    company_id text NOT NULL,
    file_id    uuid NOT NULL REFERENCES policy_file (id),
    PRIMARY KEY (version_id, position)
);
CREATE INDEX policy_version_file_file_idx ON policy_version_file (file_id);

CREATE TABLE policy_rule (
    file_id       uuid NOT NULL REFERENCES policy_file (id) ON DELETE CASCADE,
    position      int  NOT NULL,
    id            uuid NOT NULL,
    company_id    text NOT NULL,
    topic         text NOT NULL,
    country       text NOT NULL,
    contract_type text,
    text          text NOT NULL,
    section       text,
    embedding     vector(1024),
    PRIMARY KEY (file_id, position)
);

-- Activations in rollout order; the latest one per country at or before now is live.
CREATE TABLE policy_activation (
    id             uuid PRIMARY KEY,
    company_id     text        NOT NULL,
    position       int         NOT NULL,
    country        text        NOT NULL,
    version_number int         NOT NULL,
    activates_at   timestamptz NOT NULL,
    UNIQUE (company_id, position)
);

CREATE TABLE manager_group (
    id         uuid PRIMARY KEY,
    company_id text NOT NULL,
    email      text NOT NULL,
    name       text NOT NULL,
    UNIQUE (company_id, email)
);

CREATE TABLE manager (
    id            uuid PRIMARY KEY,
    company_id    text NOT NULL,
    email         text NOT NULL,
    name          text NOT NULL,
    status        text NOT NULL,
    language      text,
    home_location text,
    UNIQUE (company_id, email)
);

CREATE TABLE manager_membership (
    manager_id  uuid NOT NULL REFERENCES manager (id) ON DELETE CASCADE,
    company_id  text NOT NULL,
    group_email text NOT NULL,
    PRIMARY KEY (manager_id, group_email)
);
