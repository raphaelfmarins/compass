-- Directory roles: members of each company's admin groups (refreshed at sign-in and by the access sync), and when
-- each person was last checked against the directory, so the first request after a new sign-in checks again.
CREATE TABLE directory_admin (
    company_id text NOT NULL,
    email      text NOT NULL,
    PRIMARY KEY (company_id, email)
);

CREATE TABLE directory_check (
    company_id text        NOT NULL,
    email      text        NOT NULL,
    checked_at timestamptz NOT NULL,
    PRIMARY KEY (company_id, email)
);
