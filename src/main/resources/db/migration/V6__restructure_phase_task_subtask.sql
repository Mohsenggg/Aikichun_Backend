-- ============================================================
-- V6__restructure_phase_task_subtask.sql
-- Step 1 Roadmap Refactoring:
--   Roadmap -> Phase -> Task -> Subtask (1:N non-reusable)
--   Hybrid Check Ownership: Leaf Task XOR Subtask
-- ============================================================

-- ------------------------------------------------------------
-- 1. Pre-Migration M:N Deduplication (roadmap_stage_tasks -> 1:N)
--    Clone any old task placed in more than one roadmap_stage so
--    every placement has a unique row, preserving all check
--    assignments and trainee progress records.
-- ------------------------------------------------------------
DO $$
DECLARE
    rec RECORD;
    v_new_task_id BIGINT;
    v_dup_count INTEGER;
BEGIN
    FOR rec IN (
        SELECT rst_id, stage_id, old_task_id
        FROM (
            SELECT id AS rst_id,
                   stage_id,
                   task_id AS old_task_id,
                   ROW_NUMBER() OVER (PARTITION BY task_id ORDER BY stage_id ASC, id ASC) AS rn
            FROM roadmap_stage_tasks
        ) ranked
        WHERE rn > 1
        ORDER BY rst_id ASC
    ) LOOP
        INSERT INTO tasks (code, title, description, link, weight, active, created_at, updated_at)
        SELECT code,
               title,
               description,
               link,
               CASE WHEN weight IS NULL OR weight <= 0 THEN 10.00 ELSE weight END,
               active,
               created_at,
               updated_at
        FROM tasks
        WHERE id = rec.old_task_id
        RETURNING id INTO v_new_task_id;

        INSERT INTO task_check_assignments (task_id, check_definition_id, created_at, updated_at)
        SELECT v_new_task_id, check_definition_id, created_at, updated_at
        FROM task_check_assignments
        WHERE task_id = rec.old_task_id;

        INSERT INTO trainee_task_check_progress (
            trainee_id, task_id, check_definition_id, completed, completed_at, created_at, updated_at
        )
        SELECT trainee_id, v_new_task_id, check_definition_id, completed, completed_at, created_at, updated_at
        FROM trainee_task_check_progress
        WHERE task_id = rec.old_task_id;

        INSERT INTO trainee_task_progress (
            trainee_id, task_id, knowledge, practice, pressure, application,
            status, started_at, completed_at, created_at, updated_at
        )
        SELECT trainee_id, v_new_task_id, knowledge, practice, pressure, application,
               status, started_at, completed_at, created_at, updated_at
        FROM trainee_task_progress
        WHERE task_id = rec.old_task_id;

        UPDATE roadmap_stage_tasks
        SET task_id = v_new_task_id
        WHERE id = rec.rst_id;
    END LOOP;

    SELECT COUNT(*) INTO v_dup_count
    FROM (
        SELECT task_id
        FROM roadmap_stage_tasks
        GROUP BY task_id
        HAVING COUNT(*) > 1
    ) d;

    IF v_dup_count > 0 THEN
        RAISE EXCEPTION 'V6 migration failed: % duplicate task_id entries remain in roadmap_stage_tasks', v_dup_count;
    END IF;
END $$;

-- ------------------------------------------------------------
-- 2. Rename Core Hierarchy Tables & Normalize Columns
-- ------------------------------------------------------------

-- 2a. levels -> phases
ALTER TABLE levels RENAME TO phases;
ALTER INDEX IF EXISTS idx_levels_roadmap_id RENAME TO idx_phases_roadmap_id;
UPDATE phases SET weight = 10.00 WHERE weight IS NULL OR weight <= 0;
ALTER TABLE phases ADD CONSTRAINT chk_phases_weight_positive CHECK (weight > 0);

-- 2b. priority_stages -> priority_tasks
ALTER TABLE priority_stages RENAME TO priority_tasks;

-- 2c. old tasks -> subtasks (frees the `tasks` table name)
ALTER TABLE tasks RENAME TO subtasks;
UPDATE subtasks SET weight = 10.00 WHERE weight IS NULL OR weight <= 0;
ALTER TABLE subtasks ALTER COLUMN weight SET DEFAULT 10.00;
ALTER TABLE subtasks ALTER COLUMN weight SET NOT NULL;
ALTER TABLE subtasks ADD CONSTRAINT chk_subtasks_weight_positive CHECK (weight > 0);

ALTER TABLE subtasks ADD COLUMN task_id BIGINT;
ALTER TABLE subtasks ADD COLUMN position INTEGER;
ALTER TABLE subtasks ADD COLUMN is_main BOOLEAN NOT NULL DEFAULT FALSE;

-- 2d. roadmap_stages -> tasks
ALTER TABLE roadmap_stages RENAME TO tasks;
ALTER TABLE tasks RENAME COLUMN level_id TO phase_id;
ALTER TABLE tasks RENAME COLUMN priority_stage_id TO priority_id;
ALTER INDEX IF EXISTS idx_stages_level_id RENAME TO idx_tasks_phase_id;
ALTER INDEX IF EXISTS idx_stages_priority_stage_id RENAME TO idx_tasks_priority_id;

ALTER TABLE tasks ADD COLUMN description TEXT;
ALTER TABLE tasks ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE tasks SET weight = 10.00 WHERE weight IS NULL OR weight <= 0;
ALTER TABLE tasks ADD CONSTRAINT chk_tasks_weight_positive CHECK (weight > 0);

-- ------------------------------------------------------------
-- 3. Backfill subtasks from roadmap_stage_tasks, Handle Orphans,
--    Enforce is_main Uniqueness, & Drop Join Table
-- ------------------------------------------------------------
UPDATE subtasks s
SET task_id = rst.stage_id,
    position = rst.position,
    is_main = rst.is_main
FROM roadmap_stage_tasks rst
WHERE rst.task_id = s.id;

-- Handle orphaned subtasks (previously unlinked via removeTaskFromStage or never placed)
DO $$
DECLARE
    v_progress_orphan_count INTEGER;
    v_phase_id BIGINT;
    v_next_task_pos INTEGER;
    v_archive_task_id BIGINT;
    v_orphan RECORD;
    v_sub_pos INTEGER := 1;
    v_null_count INTEGER;
BEGIN
    -- 3a. Delete zero-progress orphans cleanly
    DELETE FROM task_check_assignments tca
    WHERE tca.task_id IN (
        SELECT s.id
        FROM subtasks s
        WHERE s.task_id IS NULL
          AND NOT EXISTS (SELECT 1 FROM trainee_task_check_progress cp WHERE cp.task_id = s.id)
          AND NOT EXISTS (SELECT 1 FROM trainee_task_progress tp WHERE tp.task_id = s.id)
    );

    DELETE FROM subtasks s
    WHERE s.task_id IS NULL
      AND NOT EXISTS (SELECT 1 FROM trainee_task_check_progress cp WHERE cp.task_id = s.id)
      AND NOT EXISTS (SELECT 1 FROM trainee_task_progress tp WHERE tp.task_id = s.id);

    -- 3b. Preserve any progress-bearing orphans under a hidden inactive archive Task
    SELECT COUNT(*) INTO v_progress_orphan_count
    FROM subtasks
    WHERE task_id IS NULL;

    IF v_progress_orphan_count > 0 THEN
        SELECT p.id INTO v_phase_id
        FROM phases p
        JOIN roadmaps r ON r.id = p.roadmap_id
        ORDER BY r.is_active DESC, p.position ASC, p.id ASC
        LIMIT 1;

        IF v_phase_id IS NULL THEN
            RAISE EXCEPTION 'V6 migration failed: % progress-bearing orphaned subtasks exist but no phases exist to anchor archive task', v_progress_orphan_count;
        END IF;

        SELECT COALESCE(MAX(t.position), 0) + 1 INTO v_next_task_pos
        FROM tasks t
        WHERE t.phase_id = v_phase_id;

        INSERT INTO tasks (phase_id, name, description, weight, position, active, created_at, updated_at)
        VALUES (
            v_phase_id,
            'Archived Legacy Items',
            'Automatically created during V6 migration to preserve trainee history for previously unassigned items.',
            10.00,
            v_next_task_pos,
            FALSE,
            NOW(),
            NOW()
        )
        RETURNING id INTO v_archive_task_id;

        FOR v_orphan IN (
            SELECT id FROM subtasks WHERE task_id IS NULL ORDER BY id ASC
        ) LOOP
            UPDATE subtasks
            SET task_id = v_archive_task_id,
                position = v_sub_pos,
                is_main = FALSE,
                active = FALSE
            WHERE id = v_orphan.id;

            v_sub_pos := v_sub_pos + 1;
        END LOOP;
    END IF;

    SELECT COUNT(*) INTO v_null_count
    FROM subtasks
    WHERE task_id IS NULL OR position IS NULL;

    IF v_null_count > 0 THEN
        RAISE EXCEPTION 'V6 migration failed: % subtasks still have NULL task_id or position', v_null_count;
    END IF;
END $$;

-- Deduplicate any legacy duplicate is_main = TRUE per task_id before adding unique index
WITH ranked_main AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY task_id ORDER BY position ASC, id ASC) AS rn
    FROM subtasks
    WHERE is_main = TRUE
)
UPDATE subtasks
SET is_main = FALSE
WHERE id IN (SELECT id FROM ranked_main WHERE rn > 1);

ALTER TABLE subtasks ALTER COLUMN task_id SET NOT NULL;
ALTER TABLE subtasks ALTER COLUMN position SET NOT NULL;
ALTER TABLE subtasks ADD CONSTRAINT fk_subtasks_task FOREIGN KEY (task_id) REFERENCES tasks(id) ON DELETE CASCADE;
CREATE INDEX idx_subtasks_task_id ON subtasks(task_id);
CREATE UNIQUE INDEX uq_subtasks_one_main_per_task ON subtasks(task_id) WHERE is_main = TRUE;

DROP TABLE roadmap_stage_tasks;

-- ------------------------------------------------------------
-- 4. Hybrid Check Assignments (check_assignments: task_id XOR subtask_id)
-- ------------------------------------------------------------
ALTER TABLE task_check_assignments RENAME TO check_assignments;
ALTER TABLE check_assignments RENAME COLUMN task_id TO subtask_id;
ALTER TABLE check_assignments ALTER COLUMN subtask_id DROP NOT NULL;
ALTER TABLE check_assignments ADD COLUMN task_id BIGINT REFERENCES tasks(id) ON DELETE CASCADE;

ALTER TABLE check_assignments DROP CONSTRAINT IF EXISTS uq_task_check_assignment;
ALTER INDEX IF EXISTS idx_assignment_task_id RENAME TO idx_check_assign_subtask_id;
ALTER INDEX IF EXISTS idx_assignment_check_id RENAME TO idx_check_assign_check_id;

ALTER TABLE check_assignments
    ADD CONSTRAINT chk_check_assign_owner CHECK (
        (task_id IS NOT NULL AND subtask_id IS NULL)
        OR (task_id IS NULL AND subtask_id IS NOT NULL)
    );

CREATE UNIQUE INDEX uq_check_assign_task
    ON check_assignments(task_id, check_definition_id)
    WHERE task_id IS NOT NULL;

CREATE UNIQUE INDEX uq_check_assign_subtask
    ON check_assignments(subtask_id, check_definition_id)
    WHERE subtask_id IS NOT NULL;

CREATE INDEX idx_check_assign_task_id ON check_assignments(task_id);

-- ------------------------------------------------------------
-- 5. Hybrid Trainee Check Progress (trainee_check_progress: task_id XOR subtask_id)
-- ------------------------------------------------------------
ALTER TABLE trainee_task_check_progress RENAME TO trainee_check_progress;
ALTER TABLE trainee_check_progress RENAME COLUMN task_id TO subtask_id;
ALTER TABLE trainee_check_progress ALTER COLUMN subtask_id DROP NOT NULL;
ALTER TABLE trainee_check_progress ADD COLUMN task_id BIGINT REFERENCES tasks(id) ON DELETE CASCADE;

ALTER TABLE trainee_check_progress DROP CONSTRAINT IF EXISTS uq_trainee_task_check;
ALTER INDEX IF EXISTS idx_check_prog_task_id RENAME TO idx_check_prog_subtask_id;

ALTER TABLE trainee_check_progress
    ADD CONSTRAINT chk_check_prog_owner CHECK (
        (task_id IS NOT NULL AND subtask_id IS NULL)
        OR (task_id IS NULL AND subtask_id IS NOT NULL)
    );

CREATE UNIQUE INDEX uq_trainee_task_check
    ON trainee_check_progress(trainee_id, task_id, check_definition_id)
    WHERE task_id IS NOT NULL;

CREATE UNIQUE INDEX uq_trainee_subtask_check
    ON trainee_check_progress(trainee_id, subtask_id, check_definition_id)
    WHERE subtask_id IS NOT NULL;

CREATE INDEX idx_check_prog_task_id ON trainee_check_progress(task_id);

-- ------------------------------------------------------------
-- 6. Legacy trainee_task_progress FK & Index Alignment
-- ------------------------------------------------------------
ALTER TABLE trainee_task_progress RENAME COLUMN task_id TO subtask_id;
ALTER TABLE trainee_task_progress RENAME CONSTRAINT uq_trainee_task TO uq_trainee_subtask;
ALTER INDEX IF EXISTS idx_progress_task_id RENAME TO idx_progress_subtask_id;
