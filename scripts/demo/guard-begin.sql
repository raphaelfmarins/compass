-- Demo guard, prepended by scripts/db-ops.sh: counts every other company's manager history and Insights rows
-- before the demo SQL runs.
CREATE TEMP TABLE demo_guard_before AS
SELECT 'manager_situation' AS source, company_id, count(*) AS n FROM manager_situation WHERE company_id <> 'varanda' GROUP BY company_id
UNION ALL
SELECT 'situation', company_id, count(*) FROM situation WHERE company_id <> 'varanda' GROUP BY company_id;
