-- Machine translations of rules for the Admin Rules list, made once per rule and language (en-US, pt-BR, fr-FR).
-- A rule id can be a file rule or a rule kept or set at publish, so there is no foreign key; a rule's text never
-- changes under its id.
CREATE TABLE rule_translation (
    rule_id    uuid        NOT NULL,
    language   text        NOT NULL,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (rule_id, language)
);
