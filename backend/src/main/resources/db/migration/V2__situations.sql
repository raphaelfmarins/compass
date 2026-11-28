-- Manager situations for Admin Insights, written by the manager answer pipeline. No conversation content and no
-- personal data: the manager is an opaque hash, used only to count distinct managers per group.
CREATE TABLE situation (
    id           uuid PRIMARY KEY,
    company_id   text        NOT NULL,
    country      text        NOT NULL,
    category     text        NOT NULL,
    outcome      text        NOT NULL,
    manager_hash text        NOT NULL,
    created_at   timestamptz NOT NULL
);
CREATE INDEX situation_company_created_idx ON situation (company_id, created_at);
