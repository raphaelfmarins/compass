-- Durable publish: a publish request waits on the draft while the publish workflow indexes its rules, then activates.
ALTER TABLE policy_version
    ADD COLUMN publish_requested_at timestamptz,
    ADD COLUMN publish_requested_by text,
    ADD COLUMN publish_progress     int;

-- The requested activation date per country; a country without a row activates when the publish completes.
CREATE TABLE policy_version_publish_activation (
    version_id   uuid        NOT NULL REFERENCES policy_version (id) ON DELETE CASCADE,
    country      text        NOT NULL,
    activates_at timestamptz NOT NULL,
    PRIMARY KEY (version_id, country)
);
