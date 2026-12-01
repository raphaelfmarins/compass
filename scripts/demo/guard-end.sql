-- Demo guard, appended by scripts/db-ops.sh: fails, and so rolls back the whole transaction, if any company other
-- than the demo company gained or lost a row.
DO $$
BEGIN
    IF EXISTS (
        WITH after AS (
            SELECT 'manager_situation' AS source, company_id, count(*) AS n FROM manager_situation WHERE company_id <> 'varanda' GROUP BY company_id
            UNION ALL
            SELECT 'situation', company_id, count(*) FROM situation WHERE company_id <> 'varanda' GROUP BY company_id
            UNION ALL
            SELECT 'gap_question', company_id, count(*) FROM gap_question WHERE company_id <> 'varanda' GROUP BY company_id
            UNION ALL
            SELECT 'gap_topic', company_id, count(*) FROM gap_topic WHERE company_id <> 'varanda' GROUP BY company_id
            UNION ALL
            SELECT 'gap_topic_text', t.company_id, count(*) FROM gap_topic_text x JOIN gap_topic t ON t.id = x.topic_id
            WHERE t.company_id <> 'varanda' GROUP BY t.company_id
        )
        (SELECT * FROM demo_guard_before EXCEPT SELECT * FROM after)
        UNION ALL
        (SELECT * FROM after EXCEPT SELECT * FROM demo_guard_before)
    ) THEN
        RAISE EXCEPTION 'Demo guard: rows of a company other than varanda changed; nothing was applied';
    END IF;
END
$$;
