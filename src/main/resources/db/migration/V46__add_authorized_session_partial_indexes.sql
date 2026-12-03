-- V46: PostgreSQL partial indexes for active sessions (90%+ smaller than full-table indexes across 12-month history)
-- and faster autovacuum on high-churn tables.

CREATE INDEX IF NOT EXISTS idx_sessions_auth_mac_exp
    ON guest_sessions (mac_address, expires_at)
    WHERE status = 'AUTHORIZED';

CREATE INDEX IF NOT EXISTS idx_sessions_auth_loc
    ON guest_sessions (location_id)
    WHERE status = 'AUTHORIZED';

ALTER TABLE guest_sessions SET (
    autovacuum_vacuum_scale_factor = 0.02,
    autovacuum_analyze_scale_factor = 0.01
);
