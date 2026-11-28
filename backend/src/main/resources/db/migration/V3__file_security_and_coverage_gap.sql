-- Security findings that block a file (status BLOCKED): MALWARE or HIDDEN_INSTRUCTIONS, with the page when known.
ALTER TABLE policy_file ADD COLUMN block_reason text;
ALTER TABLE policy_file ADD COLUMN block_page int;

-- Links that failed the reputation check; answers never recommend them.
CREATE TABLE policy_file_unsafe_link (
    file_id  uuid NOT NULL REFERENCES policy_file (id) ON DELETE CASCADE,
    position int  NOT NULL,
    url      text NOT NULL,
    PRIMARY KEY (file_id, position)
);

-- Rules of a version that come from no file of it: kept from the previous version or set by an Admin at publish.
CREATE TABLE policy_version_rule (
    version_id       uuid NOT NULL REFERENCES policy_version (id) ON DELETE CASCADE,
    position         int  NOT NULL,
    id               uuid NOT NULL,
    company_id       text NOT NULL,
    topic            text NOT NULL,
    country          text NOT NULL,
    contract_type    text,
    text             text NOT NULL,
    section          text,
    origin           text NOT NULL,
    source_file_id   uuid,
    source_file_name text,
    PRIMARY KEY (version_id, position)
);

-- Audit trail of file security findings. Never holds file content: no text, no links.
CREATE TABLE file_security_finding (
    id          uuid PRIMARY KEY,
    company_id  text        NOT NULL,
    file_id     uuid,
    file_name   text        NOT NULL,
    kind        text        NOT NULL,
    reason      text,
    page        int,
    link_count  int,
    found_at    timestamptz NOT NULL
);
CREATE INDEX file_security_finding_company_idx ON file_security_finding (company_id, found_at);
