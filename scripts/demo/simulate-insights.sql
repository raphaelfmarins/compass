-- Demo Insights simulation (docs/deploy.md, Demo data): synthetic situations for the demo company over the last
-- 26 weeks, from 8 managers in Brazil, 6 in the US and 5 in France, so every country and category clears the
-- 5-manager minimum and Insights shows data. Rows carry no conversation and no person: the manager is a 'sim-' label.
-- It also adds 3 fictitious coverage gaps (topics with their text written here, no embedding, so a real question never
-- joins them) asked by 'sim-' managers over the last 8 weeks, each from at least 5 managers.
-- Safe to run again: it replaces the previous simulation and leaves real situations and gaps alone.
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

-- Coverage gaps: fixed topic ids, so a new run replaces them.
DELETE FROM gap_question WHERE company_id = 'varanda' AND manager_hash LIKE 'sim-%';
DELETE FROM gap_topic WHERE company_id = 'varanda' AND id IN (
    '5a0c0000-0000-4000-8000-000000000001', '5a0c0000-0000-4000-8000-000000000002', '5a0c0000-0000-4000-8000-000000000003'
);

INSERT INTO gap_topic (id, company_id, title, diagnosis, impact, suggested_action, embedding, created_at)
VALUES
    ('5a0c0000-0000-4000-8000-000000000001', 'varanda', 'Leave for blood donation',
     'No policy says whether store staff may take time off to donate blood, or whether that time is paid.',
     'Managers cannot answer and send every request to HR, so answers differ between stores.',
     'Add a rule on blood donation leave: whether it is paid, the notice needed and the proof to show.',
     NULL, now() - interval '8 weeks'),
    ('5a0c0000-0000-4000-8000-000000000002', 'varanda', 'Remote work for store staff',
     'The remote work policy covers office roles only; nothing says whether store staff may work from home for admin tasks.',
     'Managers refuse or allow it case by case, which feels unfair to teams and brings repeated questions to HR.',
     'State whether store staff may do admin tasks remotely, how often, and who approves it.',
     NULL, now() - interval '8 weeks'),
    ('5a0c0000-0000-4000-8000-000000000003', 'varanda', 'Bereavement leave',
     'No US policy sets bereavement leave: how many days, for which relatives, and whether they are paid.',
     'Managers face a grieving employee without an answer and must wait for HR at a sensitive moment.',
     'Add a US bereavement rule with the days per relative, pay and how to request it.',
     NULL, now() - interval '8 weeks');

-- One question every [step] days per topic, rotating through the country's 'sim-' managers.
INSERT INTO gap_question (id, company_id, topic_id, country, category, manager_hash, created_at)
SELECT
    gen_random_uuid(),
    'varanda',
    g.topic_id::uuid,
    g.country,
    g.category,
    'sim-' || g.country || '-' || (1 + (d.day / g.step) % g.managers),
    now() - make_interval(days => d.day) - interval '3 hours'
FROM (VALUES
    ('5a0c0000-0000-4000-8000-000000000001', 'BR', 'TIME_OFF', 8, 2),
    ('5a0c0000-0000-4000-8000-000000000002', 'FR', 'SCHEDULING', 5, 3),
    ('5a0c0000-0000-4000-8000-000000000003', 'US', 'TIME_OFF', 6, 4)
) AS g(topic_id, country, category, managers, step)
CROSS JOIN generate_series(0, 55) AS d(day)
WHERE d.day % g.step = 0;

SELECT t.title, q.country, count(*) AS questions, count(DISTINCT q.manager_hash) AS managers
FROM gap_question q JOIN gap_topic t ON t.id = q.topic_id
WHERE q.company_id = 'varanda' AND q.manager_hash LIKE 'sim-%'
GROUP BY t.title, q.country ORDER BY questions DESC;
