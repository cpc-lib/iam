-- Owner: iam-authorization-service / iam_authorization
-- DEF-136: Align sys_outbox_event integrity constraints with iam_auth / iam_sharing.
-- The shared outbox relay (iam-outbox-spring-boot-starter) relies on three invariants that
-- iam_auth and iam_sharing already enforce at schema level:
--   1) claim_owner / claim_until exist if and only if the row is CLAIMED;
--   2) published_at exists if and only if the row is PUBLISHED;
--   3) retry_count never exceeds the relay's hard ceiling (20).
-- Without them, a PUBLISHED row missing published_at would be silently skipped by the
-- retention purge (`published_at IS NOT NULL`) and grow the table without bound.
--
-- Pre-flight checks (read-only; run manually before deploying to a non-empty database).
-- MySQL 8 validates existing rows when adding a CHECK, so any non-zero count below makes
-- this migration fail fast. Repair the offending rows first, then re-run the migration.
--
--   SELECT COUNT(*) FROM sys_outbox_event
--    WHERE (event_status = 'CLAIMED') <> (claim_owner IS NOT NULL AND claim_until IS NOT NULL);
--   SELECT COUNT(*) FROM sys_outbox_event
--    WHERE (event_status = 'PUBLISHED') <> (published_at IS NOT NULL);
--   SELECT COUNT(*) FROM sys_outbox_event WHERE retry_count > 20;

ALTER TABLE sys_outbox_event
    ADD CONSTRAINT ck_outbox_claim_pair CHECK (
        (event_status = 'CLAIMED' AND claim_owner IS NOT NULL AND claim_until IS NOT NULL)
        OR
        (event_status <> 'CLAIMED' AND claim_owner IS NULL AND claim_until IS NULL)
    ),
    ADD CONSTRAINT ck_outbox_published_at CHECK (
        (event_status = 'PUBLISHED' AND published_at IS NOT NULL)
        OR
        (event_status <> 'PUBLISHED' AND published_at IS NULL)
    ),
    ADD CONSTRAINT ck_outbox_retry_count CHECK (retry_count <= 20);
