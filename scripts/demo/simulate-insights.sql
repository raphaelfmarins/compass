-- Demo Insights simulation (docs/deploy.md, Demo data): synthetic situations for the demo company over the last
-- 26 weeks, from 8 managers in Brazil, 6 in the US and 5 in France, so every country and category clears the
-- 5-manager minimum and Insights shows data. Rows carry no conversation and no person: the manager is a 'sim-' label.
-- Safe to run again: it replaces the previous simulation and leaves real situations alone.
-- Run with: scripts/db-ops.sh scripts/demo/simulate-insights.sql (only on a maintainer's explicit request).

DELETE FROM situation WHERE company_id = 'varanda' AND manager_hash LIKE 'sim-%';

INSERT INTO situation (id, company_id, country, category, outcome, manager_hash, created_at)
SELECT
    gen_random_uuid(),
    'varanda',
    c.country,
    CASE
        WHEN r.category < 0.31 THEN 'TIME_OFF'
        WHEN r.category < 0.53 THEN 'SCHEDULING'
        WHEN r.category < 0.67 THEN 'SICK_LEAVE_AND_RETURN'
        WHEN r.category < 0.78 THEN 'PERFORMANCE'
        WHEN r.category < 0.86 THEN 'CONDUCT_AND_HARASSMENT'
        WHEN r.category < 0.93 THEN 'PAY'
        ELSE 'OTHER'
    END,
    CASE
        WHEN r.outcome < 0.64 THEN 'SOLVED_BY_MANAGER'
        WHEN r.outcome < 0.92 THEN 'BROUGHT_TO_HR'
        ELSE 'NOT_KNOWN'
    END,
    'sim-' || c.country || '-' || (1 + floor(r.manager * c.managers))::int,
    now() - make_interval(days => d.day) - r.time_of_day * interval '1 day'
FROM generate_series(0, 181) AS d(day)
CROSS JOIN (VALUES ('BR', 8, 4), ('US', 6, 3), ('FR', 5, 2)) AS c(country, managers, slots_per_day)
CROSS JOIN LATERAL generate_series(1, c.slots_per_day) AS s(slot)
-- The reference to d.day and s.slot makes Postgres draw new numbers for every row.
CROSS JOIN LATERAL (
    SELECT random() + 0 * d.day * s.slot AS keep, random() AS category, random() AS outcome,
           random() AS manager, random() AS time_of_day
) AS r
-- Demand grows over the period: about 40% of the slots are used 26 weeks ago, 80% today.
WHERE r.keep < 0.8 - 0.4 * d.day / 181.0;

SELECT country, count(*) AS situations, count(DISTINCT manager_hash) AS managers
FROM situation WHERE company_id = 'varanda' AND manager_hash LIKE 'sim-%'
GROUP BY country ORDER BY country;
