-- Rule topics (rule-extraction prompt v5): a fixed topic code, a free subject for the clause detail, and the
-- countries a rule applies in, so a global rule is stored once instead of once per country.
-- Rules extracted before v5 keep their free topic as the subject and file under OTHER (the HR contact for sensitive
-- cases under CONDUCT) until their file is processed again.
ALTER TABLE policy_rule ADD COLUMN subject text, ADD COLUMN countries text[];
UPDATE policy_rule SET subject = topic, countries = ARRAY[country],
    topic = CASE WHEN topic = 'hr contact for sensitive cases' THEN 'CONDUCT' ELSE 'OTHER' END;
ALTER TABLE policy_rule ALTER COLUMN subject SET NOT NULL, ALTER COLUMN countries SET NOT NULL, DROP COLUMN country;

ALTER TABLE policy_version_rule ADD COLUMN subject text, ADD COLUMN countries text[];
UPDATE policy_version_rule SET subject = topic, countries = ARRAY[country],
    topic = CASE WHEN topic = 'hr contact for sensitive cases' THEN 'CONDUCT' ELSE 'OTHER' END;
ALTER TABLE policy_version_rule ALTER COLUMN subject SET NOT NULL, ALTER COLUMN countries SET NOT NULL, DROP COLUMN country;
