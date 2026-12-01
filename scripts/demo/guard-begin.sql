-- Demo guard, prepended by scripts/db-ops.sh: counts every other company's manager history and Insights rows (coverage gaps included)
-- before the demo SQL runs.
CREATE TEMP TABLE demo_guard_before AS
SELECT 'manager_situation' AS source, company_id, count(*) AS n FROM manager_situation WHERE company_id <> 'varanda' GROUP BY company_id
UNION ALL
SELECT 'situation', company_id, count(*) FROM situation WHERE company_id <> 'varanda' GROUP BY company_id
UNION ALL
SELECT 'gap_question', company_id, count(*) FROM gap_question WHERE company_id <> 'varanda' GROUP BY company_id
UNION ALL
SELECT 'gap_topic', company_id, count(*) FROM gap_topic WHERE company_id <> 'varanda' GROUP BY company_id
UNION ALL
SELECT 'gap_topic_text', t.company_id, count(*) FROM gap_topic_text x JOIN gap_topic t ON t.id = x.topic_id
WHERE t.company_id <> 'varanda' GROUP BY t.company_id;
