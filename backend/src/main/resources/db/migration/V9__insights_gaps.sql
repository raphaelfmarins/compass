-- Coverage gaps for Admin Insights: generic topics of questions no policy covers, and one row per situation that got
-- a "not covered" answer. No conversation content and no personal data: a topic is a generic title written by the
-- model without names, dates or case details; the manager is an opaque hash, used only to count distinct managers.

-- Diagnosis, impact and suggested action are written once, when the topic is created. The embedding groups similar
-- topics; it may be NULL (demo topics), and such a topic is then never matched.
CREATE TABLE gap_topic (
    id               uuid PRIMARY KEY,
    company_id       text        NOT NULL,
    title            text        NOT NULL,
    diagnosis        text        NOT NULL,
    impact           text        NOT NULL,
    suggested_action text        NOT NULL,
    embedding        vector(1024),
    created_at       timestamptz NOT NULL
);
CREATE INDEX gap_topic_company_idx ON gap_topic (company_id);

-- Same id as the situation (and its Insights row).
CREATE TABLE gap_question (
    id           uuid PRIMARY KEY,
    company_id   text        NOT NULL,
    topic_id     uuid        NOT NULL REFERENCES gap_topic (id) ON DELETE CASCADE,
    country      text        NOT NULL,
    category     text        NOT NULL,
    manager_hash text        NOT NULL,
    created_at   timestamptz NOT NULL
);
CREATE INDEX gap_question_company_created_idx ON gap_question (company_id, created_at);
CREATE INDEX gap_question_topic_idx ON gap_question (topic_id);
