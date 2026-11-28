-- ============================================================
-- V8__introduce_level_layer.sql
-- Step 2 Roadmap Refactoring:
--   Roadmap -> Level -> Phase -> Task -> Subtask
-- ============================================================

-- ------------------------------------------------------------
-- 1. Pre-rename legacy `levels_*` objects inherited by `phases`
--    from V6 (`ALTER TABLE levels RENAME TO phases`) so the new
--    `levels` table can claim `levels_pkey` & `levels_id_seq`.
-- ------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'phases'::regclass
          AND conname = 'levels_pkey'
    ) THEN
        ALTER TABLE phases RENAME CONSTRAINT levels_pkey TO phases_pkey;
    END IF;
END $$;

ALTER SEQUENCE IF EXISTS levels_id_seq RENAME TO phases_id_seq;
ALTER TABLE phases DROP CONSTRAINT IF EXISTS levels_roadmap_id_fkey;

-- ------------------------------------------------------------
-- 2. Create new top-level `levels` table under `roadmaps`
-- ------------------------------------------------------------
CREATE TABLE levels (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    roadmap_id BIGINT NOT NULL REFERENCES roadmaps(id) ON DELETE CASCADE,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    position INTEGER NOT NULL,
    link VARCHAR(500),
    weight NUMERIC(8,2) NOT NULL DEFAULT 10.00,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_levels_name_not_blank CHECK (length(trim(name)) > 0),
    CONSTRAINT chk_levels_weight_positive CHECK (weight > 0)
);

CREATE INDEX idx_levels_roadmap_id ON levels(roadmap_id);

-- ------------------------------------------------------------
-- 3. Add nullable `phases.level_id` column
-- ------------------------------------------------------------
ALTER TABLE phases
    ADD COLUMN level_id BIGINT REFERENCES levels(id) ON DELETE CASCADE;

-- ------------------------------------------------------------
-- 4. Seed one default Level (`Level 1`) per Roadmap that owns
--    Phases, preserving exact curriculum weight sum and all
--    existing Phase IDs, positions, and weights.
-- ------------------------------------------------------------
DO $$
DECLARE
    rec RECORD;
    v_level_weight NUMERIC(8,2);
    v_level_id BIGINT;
    v_null_count INTEGER;
BEGIN
    FOR rec IN (
        SELECT DISTINCT r.id AS roadmap_id
        FROM roadmaps r
        JOIN phases p ON p.roadmap_id = r.id
        ORDER BY r.id ASC
    ) LOOP
        SELECT COALESCE(SUM(p.weight), 10.00)
        INTO v_level_weight
        FROM phases p
        WHERE p.roadmap_id = rec.roadmap_id;

        IF v_level_weight IS NULL OR v_level_weight <= 0 THEN
            v_level_weight := 10.00;
        END IF;

        INSERT INTO levels (roadmap_id, name, description, position, weight, created_at, updated_at)
        VALUES (
            rec.roadmap_id,
            'Level 1',
            NULL,
            1,
            v_level_weight,
            NOW(),
            NOW()
        )
        RETURNING id INTO v_level_id;

        UPDATE phases
        SET level_id = v_level_id
        WHERE roadmap_id = rec.roadmap_id;
    END LOOP;

    SELECT COUNT(*) INTO v_null_count
    FROM phases
    WHERE level_id IS NULL;

    IF v_null_count > 0 THEN
        RAISE EXCEPTION 'V8 migration failed: % phases still have NULL level_id', v_null_count;
    END IF;
END $$;

-- ------------------------------------------------------------
-- 5. Enforce `phases.level_id NOT NULL` and drop `roadmap_id`
-- ------------------------------------------------------------
ALTER TABLE phases ALTER COLUMN level_id SET NOT NULL;
CREATE INDEX idx_phases_level_id ON phases(level_id);
DROP INDEX IF EXISTS idx_phases_roadmap_id;
ALTER TABLE phases DROP COLUMN roadmap_id;
