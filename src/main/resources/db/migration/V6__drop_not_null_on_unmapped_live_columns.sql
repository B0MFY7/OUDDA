-- V6__drop_not_null_on_unmapped_live_columns.sql
-- Fix the live crash-loop after V5 (2026-12-06, Render deploy dep-dcaoak0u01pc73dsoqe0):
-- V5 applied ("now at version v5") and the permission_role error is gone, but the
-- app still crash-loops: BootstrapAdmin's admin-user insert now fails with
--   PSQLException: ERROR: null value in column "role_id" of relation "users"
--   violates not-null constraint
-- Cause: the live schema (built by browser copy-paste of V1-V3, never by Flyway
-- itself) still carries Laravel-era columns that V1 never defined, several of
-- them NOT NULL with no default. Hibernate never writes them (no entity maps
-- them), so every insert into those tables fails on the first such column.
-- A read-only information_schema check on the live DB (2026-12-06 19:15, 115
-- NOT NULL-no-default columns) plus a line-by-line comparison against V1/V2/V3
-- and the JPA entities proves exactly 27 offending columns, in two groups:
--  (A) 18 columns that V1/V2/V3 never define and no entity maps — pure Laravel
--      leftovers. Each one blocks inserts into its table (assets, inspections,
--      history, inventories, attachments, borrowing, maintenance, users).
--  (B) 9 columns that V1 defines as NULLABLE but the live variant made NOT NULL
--      (users.username, assets.location_id, asset_inventory_items.asset_id,
--      borrowing_records.borrowed_at, borrowing_requests.purpose,
--      maintenance_records.description, maintenance_requests.title,
--      notifications.message, notifications.type). The entities may leave them
--      unset in some flows; relaxing them restores exact V1 parity.
-- Fix: DROP NOT NULL on all 27. No DROP/DELETE/TRUNCATE; no data is touched
-- (the affected tables are empty except the seed data, and NULL is allowed by
-- every foreign key involved). The DO block applies each change only where the
-- column exists and is currently NOT NULL, so this migration is idempotent and
-- a no-op on a fresh V1-correct schema (where the group-A columns do not exist
-- at all) — the migration chain stays reproducible.
-- Verified before writing: every (table, column) below appears as NOT NULL with
-- no default in the live information_schema dump of 2026-12-06 19:15, and every
-- group-A column is absent from V1/V2/V3 and from all JPA entities.
DO $$
DECLARE
    rec RECORD;
BEGIN
    FOR rec IN
        -- (A) Unmapped Laravel leftovers — block inserts (18)
        SELECT 'users' AS t, 'role_id' AS c UNION ALL
        SELECT 'assets', 'asset_code' UNION ALL
        SELECT 'asset_locations', 'code' UNION ALL
        SELECT 'asset_inspections', 'inspector_id' UNION ALL
        SELECT 'asset_inspections', 'inspection_date' UNION ALL
        SELECT 'asset_history', 'action' UNION ALL
        SELECT 'asset_history', 'action_date' UNION ALL
        SELECT 'asset_inventories', 'title' UNION ALL
        SELECT 'asset_inventories', 'inventory_date' UNION ALL
        SELECT 'attachments', 'entity_type' UNION ALL
        SELECT 'attachments', 'entity_id' UNION ALL
        SELECT 'attachments', 'file_path' UNION ALL
        SELECT 'borrowing_records', 'user_id' UNION ALL
        SELECT 'borrowing_records', 'due_date' UNION ALL
        SELECT 'borrowing_requests', 'required_from_date' UNION ALL
        SELECT 'borrowing_requests', 'required_to_date' UNION ALL
        SELECT 'maintenance_records', 'maintenance_date' UNION ALL
        SELECT 'maintenance_requests', 'user_id' UNION ALL
        -- (B) V1-nullable columns the live variant made NOT NULL (9)
        SELECT 'users', 'username' UNION ALL
        SELECT 'assets', 'location_id' UNION ALL
        SELECT 'asset_inventory_items', 'asset_id' UNION ALL
        SELECT 'borrowing_records', 'borrowed_at' UNION ALL
        SELECT 'borrowing_requests', 'purpose' UNION ALL
        SELECT 'maintenance_records', 'description' UNION ALL
        SELECT 'maintenance_requests', 'title' UNION ALL
        SELECT 'notifications', 'message' UNION ALL
        SELECT 'notifications', 'type'
    LOOP
        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = 'public'
              AND table_name = rec.t
              AND column_name = rec.c
              AND is_nullable = 'NO'
        ) THEN
            EXECUTE format('ALTER TABLE %I ALTER COLUMN %I DROP NOT NULL', rec.t, rec.c);
        END IF;
    END LOOP;
END $$;
