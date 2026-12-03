-- V47: Fine-tune autovacuum for high-churn tables that V46 did not cover.
--
-- access_logs_retention: written continuously on every session event; hot rows turn DEAD
-- quickly as records age past the 30-day retention window and are mass-deleted.
-- audit_events: similar write pattern – every portal login generates ≥1 audit
-- row, so dead-tuple bloat accumulates between default 20% vacuums.
--
-- Lowering scale_factor to 2 % triggers autovacuum ~10× more often on these
-- tables, keeping heap bloat and sequential-scan cost flat regardless of history
-- size.  Existing guest_sessions settings were applied in V46.

ALTER TABLE access_logs_retention SET (
    autovacuum_vacuum_scale_factor  = 0.02,
    autovacuum_analyze_scale_factor = 0.01
);

ALTER TABLE audit_events SET (
    autovacuum_vacuum_scale_factor  = 0.02,
    autovacuum_analyze_scale_factor = 0.01
);
