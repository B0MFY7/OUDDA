-- V5__fix_join_table_audit_defaults.sql
-- Fix the live crash-loop (2026-12-06, Render deploy dep-dcao0159, "Deploy succeeded | Live"):
-- Flyway V4 applied and Hibernate validation passed, but the app crashed on every
-- boot in DataSeeder.grantDefaults (DataSeeder.java:77) with
--   PSQLException: ERROR: null value in column "created_at" of relation
--   "permission_role" violates not-null constraint
--   Failing row contains (1, 1, 70, null, null)
-- Cause: permission_role and role_user are plain @JoinTable mappings (there is no
-- PermissionRole / RoleUser entity). Hibernate's join-table insert writes only the
-- two foreign-key columns; it never populates the audit columns V1 added to these
-- tables. version and id are safe (DEFAULT 0 / IDENTITY), but created_at is
-- NOT NULL with no default, so the first permission grant of every boot fails,
-- the @Transactional seeder rolls back (which is also why role ids advanced:
-- boot 1 consumed ids 1-8, boot 2 re-created the roles as 9-16), and the
-- ApplicationContext fails to start -> Render restarts -> the same crash repeats.
-- The bootstrap super admin never ran, so no admin account exists yet.
-- Fix: give created_at a server-side default on both join tables and relax the
-- NOT NULL, so Hibernate's join-table inserts succeed while the audit intent
-- (a timestamp on every row) is preserved. No DROP/DELETE/TRUNCATE; safe on a
-- schema that already has defaults (both ALTERs are idempotent in effect).
-- The same defect would hit role_user next (bootstrap assigns the super-admin
-- role via the User.roles collection), so both tables are fixed here.
ALTER TABLE permission_role ALTER COLUMN created_at SET DEFAULT NOW();
ALTER TABLE permission_role ALTER COLUMN created_at DROP NOT NULL;
ALTER TABLE role_user ALTER COLUMN created_at SET DEFAULT NOW();
ALTER TABLE role_user ALTER COLUMN created_at DROP NOT NULL;
