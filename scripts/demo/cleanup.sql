-- Demo cleanup (docs/deploy.md, Demo data): empties the demo company's manager history and Insights (coverage gaps
-- included), so the demo starts from a clean state. Policies, rules, settings and every other company are untouched.
-- Run with: scripts/db-ops.sh scripts/demo/cleanup.sql (only on a maintainer's explicit request).

DELETE FROM manager_situation WHERE company_id = 'varanda'; -- messages are removed with their situation (cascade)
DELETE FROM situation WHERE company_id = 'varanda';
DELETE FROM gap_question WHERE company_id = 'varanda';
DELETE FROM gap_topic WHERE company_id = 'varanda'; -- with their texts (cascade)

SELECT
    (SELECT count(*) FROM manager_situation WHERE company_id = 'varanda') AS manager_situations_left,
    (SELECT count(*) FROM situation WHERE company_id = 'varanda') AS insights_situations_left,
    (SELECT count(*) FROM gap_question WHERE company_id = 'varanda') AS gap_questions_left,
    (SELECT count(*) FROM gap_topic WHERE company_id = 'varanda') AS gap_topics_left;
