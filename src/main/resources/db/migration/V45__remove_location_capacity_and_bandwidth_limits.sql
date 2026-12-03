ALTER TABLE wifi_locations DROP COLUMN IF EXISTS max_concurrent_users;
ALTER TABLE wifi_locations DROP COLUMN IF EXISTS max_bandwidth_mbps;

DROP TABLE IF EXISTS network_bandwidth_policies;

DELETE FROM system_settings
WHERE setting_key IN ('session.max_concurrent_users', 'session.guest.max_bandwidth_mbps');
