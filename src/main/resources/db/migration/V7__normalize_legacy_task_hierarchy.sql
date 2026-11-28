-- ============================================================
-- V7__normalize_legacy_task_hierarchy.sql
-- Normalize legacy V5 hollow unnamed 1-subtask wrapper rows into
-- direct Tasks, backfill any remaining unnamed Tasks, and enforce
-- non-blank Task names at the schema level.
-- ============================================================

-- ------------------------------------------------------------
-- 1. Widen tasks.name to VARCHAR(255) to safely hold subtask titles
-- ------------------------------------------------------------
ALTER TABLE tasks ALTER COLUMN name TYPE VARCHAR(255);

-- ------------------------------------------------------------
-- 2. Extend legacy trainee_task_progress to support task_id XOR subtask_id
--    so collapsing wrapper subtasks preserves any legacy 4-competency rows
-- ------------------------------------------------------------
ALTER TABLE trainee_task_progress ALTER COLUMN subtask_id DROP NOT NULL;
ALTER TABLE trainee_task_progress ADD COLUMN IF NOT EXISTS task_id BIGINT REFERENCES tasks(id) ON DELETE CASCADE;
ALTER TABLE trainee_task_progress DROP CONSTRAINT IF EXISTS uq_trainee_subtask;

ALTER TABLE trainee_task_progress
    ADD CONSTRAINT chk_legacy_prog_owner CHECK (
        (task_id IS NOT NULL AND subtask_id IS NULL)
        OR (task_id IS NULL AND subtask_id IS NOT NULL)
    );

CREATE UNIQUE INDEX uq_legacy_prog_task
    ON trainee_task_progress(trainee_id, task_id)
    WHERE task_id IS NOT NULL;

CREATE UNIQUE INDEX uq_legacy_prog_subtask
    ON trainee_task_progress(trainee_id, subtask_id)
    WHERE subtask_id IS NOT NULL;

CREATE INDEX idx_progress_task_id ON trainee_task_progress(task_id);

-- ------------------------------------------------------------
-- 3. Collapse strictly unnamed 1-subtask legacy wrapper rows
--    into direct Tasks (preserving Task IDs, weights, positions,
--    check_assignments, trainee_check_progress, and legacy progress)
-- ------------------------------------------------------------
DO $$
DECLARE
    rec RECORD;
    v_existing_task_refs INTEGER;
    v_remaining_blank INTEGER;
BEGIN
    FOR rec IN (
        SELECT t.id AS task_id,
               s.id AS subtask_id,
               s.code AS sub_code,
               s.title AS sub_title,
               s.description AS sub_description,
               s.link AS sub_link,
               s.active AS sub_active
        FROM tasks t
        JOIN subtasks s ON s.task_id = t.id
        WHERE (t.name IS NULL OR trim(t.name) = '')
          AND (SELECT COUNT(*) FROM subtasks s2 WHERE s2.task_id = t.id) = 1
        ORDER BY t.id ASC
    ) LOOP
        -- Guard against pre-existing direct task-level rows before repointing
        SELECT (
            (SELECT COUNT(*) FROM check_assignments WHERE task_id = rec.task_id) +
            (SELECT COUNT(*) FROM trainee_check_progress WHERE task_id = rec.task_id) +
            (SELECT COUNT(*) FROM trainee_task_progress WHERE task_id = rec.task_id)
        ) INTO v_existing_task_refs;

        IF v_existing_task_refs > 0 THEN
            RAISE EXCEPTION 'V7 migration aborted: wrapper task_id=% already has % direct task-level references',
                rec.task_id, v_existing_task_refs;
        END IF;

        -- Promote subtask metadata onto its parent Task row
        UPDATE tasks t
        SET name = COALESCE(
                NULLIF(trim(rec.sub_title), ''),
                NULLIF(trim(t.code), ''),
                NULLIF(trim(rec.sub_code), ''),
                'Task ' || t.position
            ),
            code = COALESCE(NULLIF(trim(t.code), ''), NULLIF(trim(rec.sub_code), '')),
            description = COALESCE(NULLIF(trim(t.description), ''), NULLIF(trim(rec.sub_description), '')),
            link = COALESCE(NULLIF(trim(t.link), ''), NULLIF(trim(rec.sub_link), '')),
            active = (t.active AND rec.sub_active)
        WHERE t.id = rec.task_id;

        -- Atomically repoint check_assignments (single UPDATE satisfies XOR check)
        UPDATE check_assignments
        SET task_id = rec.task_id,
            subtask_id = NULL
        WHERE subtask_id = rec.subtask_id;

        -- Atomically repoint trainee_check_progress (zero progress loss)
        UPDATE trainee_check_progress
        SET task_id = rec.task_id,
            subtask_id = NULL
        WHERE subtask_id = rec.subtask_id;

        -- Atomically repoint any legacy trainee_task_progress rows
        UPDATE trainee_task_progress
        SET task_id = rec.task_id,
            subtask_id = NULL
        WHERE subtask_id = rec.subtask_id;

        -- Remove the now-redundant wrapper subtask row
        DELETE FROM subtasks WHERE id = rec.subtask_id;
    END LOOP;

    -- --------------------------------------------------------
    -- 4. Backfill any remaining blank Task names (e.g., unnamed
    --    multi-subtask Tasks such as FND-K)
    -- --------------------------------------------------------
    UPDATE tasks
    SET name = COALESCE(NULLIF(trim(code), ''), 'Task ' || position)
    WHERE name IS NULL OR trim(name) = '';

    SELECT COUNT(*) INTO v_remaining_blank
    FROM tasks
    WHERE name IS NULL OR trim(name) = '';

    IF v_remaining_blank > 0 THEN
        RAISE EXCEPTION 'V7 migration failed: % tasks still have null or blank name', v_remaining_blank;
    END IF;
END $$;

-- ------------------------------------------------------------
-- 5. Enforce permanent non-blank Task name invariant
-- ------------------------------------------------------------
ALTER TABLE tasks ALTER COLUMN name SET NOT NULL;
ALTER TABLE tasks ADD CONSTRAINT chk_tasks_name_not_blank CHECK (length(trim(name)) > 0);
