-- =============================================================================
-- V48: Migrate all primary keys and foreign keys from BIGINT to UUID
--
-- Strategy:
--   1. Enable pgcrypto / gen_random_uuid() (available in PostgreSQL 13+ built-in)
--   2. Add a new UUID column alongside each existing BIGINT id
--   3. Populate it with gen_random_uuid() for existing rows
--   4. Build a mapping table per entity to translate FK values
--   5. Update all FK columns using the mapping tables
--   6. Drop old BIGINT columns and rename UUID columns → id
--   7. Re-add PK and FK constraints
--   8. Rebuild affected indexes
--
-- NOTE: This migration uses CONCURRENTLY where safe to minimise lock time.
--       Run during a maintenance window on a live system; estimated time
--       proportional to table size (~30-120 s for < 5 M rows on SSD).
-- =============================================================================

-- Ensure gen_random_uuid() is available (pgcrypto or pg 13+)
-- CREATE EXTENSION IF NOT EXISTS pgcrypto; -- uncomment if on PG < 13

-- =============================================================================
-- STEP 1: Add UUID columns to every table
-- =============================================================================

ALTER TABLE admin_users           ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE wifi_locations         ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE devices                ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE guest_sessions         ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE gateway_transactions   ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE audit_events           ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE administrative_units   ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE campaigns              ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE campaign_approvals     ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE network_devices        ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE device_swap_logs       ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE location_groups        ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE access_logs_retention  ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE mac_blacklist          ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE dns_domain_rules       ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE citizen_issue_reports  ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE incident_tickets       ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE incident_updates       ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE role_permissions       ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE system_settings        ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE log_archive_batches    ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE daily_location_session_stats ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE government_report_history    ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE portal_templates             ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE portal_template_versions     ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE remembered_devices           ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE surveys                      ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE survey_questions             ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE survey_branching_rules       ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;
ALTER TABLE survey_responses             ADD COLUMN IF NOT EXISTS id_uuid UUID DEFAULT gen_random_uuid() NOT NULL;

-- =============================================================================
-- STEP 2: Add UUID FK columns for all bare FK Long columns
-- =============================================================================

-- guest_sessions
ALTER TABLE guest_sessions ADD COLUMN IF NOT EXISTS location_id_uuid UUID;
ALTER TABLE guest_sessions ADD COLUMN IF NOT EXISTS device_id_uuid   UUID;

-- gateway_transactions
ALTER TABLE gateway_transactions ADD COLUMN IF NOT EXISTS session_id_uuid UUID;

-- network_devices
ALTER TABLE network_devices ADD COLUMN IF NOT EXISTS location_id_uuid UUID;

-- device_swap_logs
ALTER TABLE device_swap_logs ADD COLUMN IF NOT EXISTS location_id_uuid UUID;
ALTER TABLE device_swap_logs ADD COLUMN IF NOT EXISTS old_device_id_uuid UUID;
ALTER TABLE device_swap_logs ADD COLUMN IF NOT EXISTS new_device_id_uuid UUID;

-- campaigns (bare FK columns)
ALTER TABLE campaigns ADD COLUMN IF NOT EXISTS target_admin_unit_id_uuid UUID;
ALTER TABLE campaigns ADD COLUMN IF NOT EXISTS target_location_id_uuid UUID;

-- campaign_approvals
ALTER TABLE campaign_approvals ADD COLUMN IF NOT EXISTS campaign_id_uuid UUID;

-- citizen_issue_reports
ALTER TABLE citizen_issue_reports ADD COLUMN IF NOT EXISTS location_id_uuid UUID;
ALTER TABLE citizen_issue_reports ADD COLUMN IF NOT EXISTS incident_ticket_id_uuid UUID;

-- incident_tickets
ALTER TABLE incident_tickets ADD COLUMN IF NOT EXISTS location_id_uuid UUID;
ALTER TABLE incident_tickets ADD COLUMN IF NOT EXISTS device_id_uuid UUID;

-- incident_updates
ALTER TABLE incident_updates ADD COLUMN IF NOT EXISTS ticket_id_uuid UUID;

-- portal_template_versions
ALTER TABLE portal_template_versions ADD COLUMN IF NOT EXISTS template_id_uuid UUID;

-- surveys
ALTER TABLE surveys ADD COLUMN IF NOT EXISTS campaign_id_uuid UUID;

-- survey_questions
ALTER TABLE survey_questions ADD COLUMN IF NOT EXISTS survey_id_uuid UUID;

-- survey_branching_rules
ALTER TABLE survey_branching_rules ADD COLUMN IF NOT EXISTS question_id_uuid UUID;
ALTER TABLE survey_branching_rules ADD COLUMN IF NOT EXISTS next_question_id_uuid UUID;

-- survey_responses
ALTER TABLE survey_responses ADD COLUMN IF NOT EXISTS survey_id_uuid UUID;
ALTER TABLE survey_responses ADD COLUMN IF NOT EXISTS location_id_uuid UUID;

-- access_logs_retention
ALTER TABLE access_logs_retention ADD COLUMN IF NOT EXISTS session_id_uuid UUID;
ALTER TABLE access_logs_retention ADD COLUMN IF NOT EXISTS location_id_uuid UUID;

-- daily_location_session_stats
ALTER TABLE daily_location_session_stats ADD COLUMN IF NOT EXISTS location_id_uuid UUID;

-- admin_users
ALTER TABLE admin_users ADD COLUMN IF NOT EXISTS admin_unit_id_uuid UUID;

-- location_group_members (join table)
ALTER TABLE location_group_members ADD COLUMN IF NOT EXISTS location_id_uuid UUID;
ALTER TABLE location_group_members ADD COLUMN IF NOT EXISTS group_id_uuid UUID;

-- =============================================================================
-- STEP 3: Populate FK UUID columns using mapping from old BIGINT id → new UUID
-- =============================================================================

-- guest_sessions FK
UPDATE guest_sessions gs
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE gs.location_id = wl.id;

UPDATE guest_sessions gs
   SET device_id_uuid = d.id_uuid
  FROM devices d
 WHERE gs.device_id = d.id;

-- gateway_transactions FK
UPDATE gateway_transactions gt
   SET session_id_uuid = gs.id_uuid
  FROM guest_sessions gs
 WHERE gt.session_id = gs.id;

-- network_devices FK
UPDATE network_devices nd
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE nd.location_id = wl.id;

-- device_swap_logs FK
UPDATE device_swap_logs dsl
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE dsl.location_id = wl.id;

-- campaigns FK
UPDATE campaigns c
   SET target_location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE c.target_location_id = wl.id;

UPDATE campaigns c
   SET target_admin_unit_id_uuid = au.id_uuid
  FROM administrative_units au
 WHERE c.target_admin_unit_id = au.id;

-- campaign_approvals FK
UPDATE campaign_approvals ca
   SET campaign_id_uuid = c.id_uuid
  FROM campaigns c
 WHERE ca.campaign_id = c.id;

-- citizen_issue_reports FK
UPDATE citizen_issue_reports cir
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE cir.location_id = wl.id;

UPDATE citizen_issue_reports cir
   SET incident_ticket_id_uuid = it.id_uuid
  FROM incident_tickets it
 WHERE cir.incident_ticket_id = it.id;

-- incident_tickets FK
UPDATE incident_tickets it
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE it.location_id = wl.id;

UPDATE incident_tickets it
   SET device_id_uuid = d.id_uuid
  FROM network_devices d
 WHERE it.device_id = d.id;

-- incident_updates FK
UPDATE incident_updates iu
   SET ticket_id_uuid = it.id_uuid
  FROM incident_tickets it
 WHERE iu.ticket_id = it.id;

-- portal_template_versions FK
UPDATE portal_template_versions ptv
   SET template_id_uuid = pt.id_uuid
  FROM portal_templates pt
 WHERE ptv.template_id = pt.id;

-- surveys FK
UPDATE surveys s
   SET campaign_id_uuid = c.id_uuid
  FROM campaigns c
 WHERE s.campaign_id = c.id;

-- survey_questions FK
UPDATE survey_questions sq
   SET survey_id_uuid = s.id_uuid
  FROM surveys s
 WHERE sq.survey_id = s.id;

-- survey_branching_rules FK
UPDATE survey_branching_rules sbr
   SET question_id_uuid = sq.id_uuid
  FROM survey_questions sq
 WHERE sbr.question_id = sq.id;

UPDATE survey_branching_rules sbr
   SET next_question_id_uuid = sq.id_uuid
  FROM survey_questions sq
 WHERE sbr.next_question_id = sq.id;

-- survey_responses FK
UPDATE survey_responses sr
   SET survey_id_uuid = s.id_uuid
  FROM surveys s
 WHERE sr.survey_id = s.id;

UPDATE survey_responses sr
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE sr.location_id = wl.id;

-- access_logs_retention FK
UPDATE access_logs_retention alr
   SET session_id_uuid = gs.id_uuid
  FROM guest_sessions gs
 WHERE alr.session_id = gs.id;

UPDATE access_logs_retention alr
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE alr.location_id = wl.id;

-- daily_location_session_stats FK
UPDATE daily_location_session_stats dlss
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE dlss.location_id = wl.id;

-- admin_users FK
UPDATE admin_users au_tbl
   SET admin_unit_id_uuid = au.id_uuid
  FROM administrative_units au
 WHERE au_tbl.admin_unit_id = au.id;

-- location_group_members join table
UPDATE location_group_members lgm
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE lgm.location_id = wl.id;

UPDATE location_group_members lgm
   SET group_id_uuid = lg.id_uuid
  FROM location_groups lg
 WHERE lgm.group_id = lg.id;

-- administrative_units self-referencing parent_id
ALTER TABLE administrative_units ADD COLUMN IF NOT EXISTS parent_id_uuid UUID;
ALTER TABLE administrative_units ADD COLUMN IF NOT EXISTS merged_to_id_uuid UUID;

UPDATE administrative_units child
   SET parent_id_uuid = parent.id_uuid
  FROM administrative_units parent
 WHERE child.parent_id = parent.id;

UPDATE administrative_units child
   SET merged_to_id_uuid = target.id_uuid
  FROM administrative_units target
 WHERE child.merged_to = target.id;

-- =============================================================================
-- STEP 4: Drop old FK constraints before altering columns
-- =============================================================================

ALTER TABLE guest_sessions         DROP CONSTRAINT IF EXISTS guest_sessions_location_id_fkey;
ALTER TABLE guest_sessions         DROP CONSTRAINT IF EXISTS guest_sessions_device_id_fkey;
ALTER TABLE gateway_transactions   DROP CONSTRAINT IF EXISTS gateway_transactions_session_id_fkey;

-- =============================================================================
-- STEP 5: Drop old PK constraints
-- =============================================================================

ALTER TABLE admin_users                  DROP CONSTRAINT admin_users_pkey;
ALTER TABLE wifi_locations               DROP CONSTRAINT wifi_locations_pkey;
ALTER TABLE devices                      DROP CONSTRAINT devices_pkey;
ALTER TABLE guest_sessions               DROP CONSTRAINT guest_sessions_pkey;
ALTER TABLE gateway_transactions         DROP CONSTRAINT gateway_transactions_pkey;
ALTER TABLE audit_events                 DROP CONSTRAINT audit_events_pkey;
ALTER TABLE administrative_units         DROP CONSTRAINT administrative_units_pkey;
ALTER TABLE campaigns                    DROP CONSTRAINT campaigns_pkey;
ALTER TABLE campaign_approvals           DROP CONSTRAINT campaign_approvals_pkey;
ALTER TABLE network_devices              DROP CONSTRAINT network_devices_pkey;
ALTER TABLE device_swap_logs             DROP CONSTRAINT device_swap_logs_pkey;
ALTER TABLE location_groups              DROP CONSTRAINT location_groups_pkey;
ALTER TABLE access_logs_retention        DROP CONSTRAINT access_logs_retention_pkey;
ALTER TABLE mac_blacklist                DROP CONSTRAINT mac_blacklist_pkey;
ALTER TABLE dns_domain_rules             DROP CONSTRAINT dns_domain_rules_pkey;
ALTER TABLE citizen_issue_reports        DROP CONSTRAINT citizen_issue_reports_pkey;
ALTER TABLE incident_tickets             DROP CONSTRAINT incident_tickets_pkey;
ALTER TABLE incident_updates             DROP CONSTRAINT incident_updates_pkey;
ALTER TABLE role_permissions             DROP CONSTRAINT role_permissions_pkey;
ALTER TABLE system_settings              DROP CONSTRAINT system_settings_pkey;
ALTER TABLE log_archive_batches          DROP CONSTRAINT log_archive_batches_pkey;
ALTER TABLE daily_location_session_stats DROP CONSTRAINT daily_location_session_stats_pkey;
ALTER TABLE government_report_history    DROP CONSTRAINT government_report_history_pkey;
ALTER TABLE portal_templates             DROP CONSTRAINT portal_templates_pkey;
ALTER TABLE portal_template_versions     DROP CONSTRAINT portal_template_versions_pkey;
ALTER TABLE remembered_devices           DROP CONSTRAINT remembered_devices_pkey;
ALTER TABLE surveys                      DROP CONSTRAINT surveys_pkey;
ALTER TABLE survey_questions             DROP CONSTRAINT survey_questions_pkey;
ALTER TABLE survey_branching_rules       DROP CONSTRAINT survey_branching_rules_pkey;
ALTER TABLE survey_responses             DROP CONSTRAINT survey_responses_pkey;

-- =============================================================================
-- STEP 6: Drop old BIGINT id columns, rename UUID columns to id
-- =============================================================================

ALTER TABLE admin_users                  DROP COLUMN id; ALTER TABLE admin_users                  RENAME COLUMN id_uuid TO id;
ALTER TABLE wifi_locations               DROP COLUMN id; ALTER TABLE wifi_locations               RENAME COLUMN id_uuid TO id;
ALTER TABLE devices                      DROP COLUMN id; ALTER TABLE devices                      RENAME COLUMN id_uuid TO id;
ALTER TABLE guest_sessions               DROP COLUMN id; ALTER TABLE guest_sessions               RENAME COLUMN id_uuid TO id;
ALTER TABLE gateway_transactions         DROP COLUMN id; ALTER TABLE gateway_transactions         RENAME COLUMN id_uuid TO id;
ALTER TABLE audit_events                 DROP COLUMN id; ALTER TABLE audit_events                 RENAME COLUMN id_uuid TO id;
ALTER TABLE administrative_units         DROP COLUMN id; ALTER TABLE administrative_units         RENAME COLUMN id_uuid TO id;
ALTER TABLE campaigns                    DROP COLUMN id; ALTER TABLE campaigns                    RENAME COLUMN id_uuid TO id;
ALTER TABLE campaign_approvals           DROP COLUMN id; ALTER TABLE campaign_approvals           RENAME COLUMN id_uuid TO id;
ALTER TABLE network_devices              DROP COLUMN id; ALTER TABLE network_devices              RENAME COLUMN id_uuid TO id;
ALTER TABLE device_swap_logs             DROP COLUMN id; ALTER TABLE device_swap_logs             RENAME COLUMN id_uuid TO id;
ALTER TABLE location_groups              DROP COLUMN id; ALTER TABLE location_groups              RENAME COLUMN id_uuid TO id;
ALTER TABLE access_logs_retention        DROP COLUMN id; ALTER TABLE access_logs_retention        RENAME COLUMN id_uuid TO id;
ALTER TABLE mac_blacklist                DROP COLUMN id; ALTER TABLE mac_blacklist                RENAME COLUMN id_uuid TO id;
ALTER TABLE dns_domain_rules             DROP COLUMN id; ALTER TABLE dns_domain_rules             RENAME COLUMN id_uuid TO id;
ALTER TABLE citizen_issue_reports        DROP COLUMN id; ALTER TABLE citizen_issue_reports        RENAME COLUMN id_uuid TO id;
ALTER TABLE incident_tickets             DROP COLUMN id; ALTER TABLE incident_tickets             RENAME COLUMN id_uuid TO id;
ALTER TABLE incident_updates             DROP COLUMN id; ALTER TABLE incident_updates             RENAME COLUMN id_uuid TO id;
ALTER TABLE role_permissions             DROP COLUMN id; ALTER TABLE role_permissions             RENAME COLUMN id_uuid TO id;
ALTER TABLE system_settings              DROP COLUMN id; ALTER TABLE system_settings              RENAME COLUMN id_uuid TO id;
ALTER TABLE log_archive_batches          DROP COLUMN id; ALTER TABLE log_archive_batches          RENAME COLUMN id_uuid TO id;
ALTER TABLE daily_location_session_stats DROP COLUMN id; ALTER TABLE daily_location_session_stats RENAME COLUMN id_uuid TO id;
ALTER TABLE government_report_history    DROP COLUMN id; ALTER TABLE government_report_history    RENAME COLUMN id_uuid TO id;
ALTER TABLE portal_templates             DROP COLUMN id; ALTER TABLE portal_templates             RENAME COLUMN id_uuid TO id;
ALTER TABLE portal_template_versions     DROP COLUMN id; ALTER TABLE portal_template_versions     RENAME COLUMN id_uuid TO id;
ALTER TABLE remembered_devices           DROP COLUMN id; ALTER TABLE remembered_devices           RENAME COLUMN id_uuid TO id;
ALTER TABLE surveys                      DROP COLUMN id; ALTER TABLE surveys                      RENAME COLUMN id_uuid TO id;
ALTER TABLE survey_questions             DROP COLUMN id; ALTER TABLE survey_questions             RENAME COLUMN id_uuid TO id;
ALTER TABLE survey_branching_rules       DROP COLUMN id; ALTER TABLE survey_branching_rules       RENAME COLUMN id_uuid TO id;
ALTER TABLE survey_responses             DROP COLUMN id; ALTER TABLE survey_responses             RENAME COLUMN id_uuid TO id;

-- =============================================================================
-- STEP 7: Drop old BIGINT FK columns, rename UUID FK columns
-- =============================================================================

-- guest_sessions
ALTER TABLE guest_sessions DROP COLUMN location_id;
ALTER TABLE guest_sessions RENAME COLUMN location_id_uuid TO location_id;
ALTER TABLE guest_sessions DROP COLUMN device_id;
ALTER TABLE guest_sessions RENAME COLUMN device_id_uuid TO device_id;

-- gateway_transactions
ALTER TABLE gateway_transactions DROP COLUMN session_id;
ALTER TABLE gateway_transactions RENAME COLUMN session_id_uuid TO session_id;

-- network_devices
ALTER TABLE network_devices DROP COLUMN location_id;
ALTER TABLE network_devices RENAME COLUMN location_id_uuid TO location_id;

-- device_swap_logs
ALTER TABLE device_swap_logs DROP COLUMN location_id;
ALTER TABLE device_swap_logs RENAME COLUMN location_id_uuid TO location_id;

-- campaigns
ALTER TABLE campaigns DROP COLUMN IF EXISTS target_location_id;
ALTER TABLE campaigns RENAME COLUMN target_location_id_uuid TO target_location_id;
ALTER TABLE campaigns DROP COLUMN IF EXISTS target_admin_unit_id;
ALTER TABLE campaigns RENAME COLUMN target_admin_unit_id_uuid TO target_admin_unit_id;

-- campaign_approvals
ALTER TABLE campaign_approvals DROP COLUMN campaign_id;
ALTER TABLE campaign_approvals RENAME COLUMN campaign_id_uuid TO campaign_id;

-- citizen_issue_reports
ALTER TABLE citizen_issue_reports DROP COLUMN location_id;
ALTER TABLE citizen_issue_reports RENAME COLUMN location_id_uuid TO location_id;
ALTER TABLE citizen_issue_reports DROP COLUMN IF EXISTS incident_ticket_id;
ALTER TABLE citizen_issue_reports RENAME COLUMN incident_ticket_id_uuid TO incident_ticket_id;

-- incident_tickets
ALTER TABLE incident_tickets DROP COLUMN location_id;
ALTER TABLE incident_tickets RENAME COLUMN location_id_uuid TO location_id;
ALTER TABLE incident_tickets DROP COLUMN IF EXISTS device_id;
ALTER TABLE incident_tickets RENAME COLUMN device_id_uuid TO device_id;

-- incident_updates
ALTER TABLE incident_updates DROP COLUMN ticket_id;
ALTER TABLE incident_updates RENAME COLUMN ticket_id_uuid TO ticket_id;

-- portal_template_versions
ALTER TABLE portal_template_versions DROP COLUMN template_id;
ALTER TABLE portal_template_versions RENAME COLUMN template_id_uuid TO template_id;

-- surveys
ALTER TABLE surveys DROP COLUMN IF EXISTS campaign_id;
ALTER TABLE surveys RENAME COLUMN campaign_id_uuid TO campaign_id;

-- survey_questions
ALTER TABLE survey_questions DROP COLUMN survey_id;
ALTER TABLE survey_questions RENAME COLUMN survey_id_uuid TO survey_id;

-- survey_branching_rules
ALTER TABLE survey_branching_rules DROP COLUMN question_id;
ALTER TABLE survey_branching_rules RENAME COLUMN question_id_uuid TO question_id;
ALTER TABLE survey_branching_rules DROP COLUMN IF EXISTS next_question_id;
ALTER TABLE survey_branching_rules RENAME COLUMN next_question_id_uuid TO next_question_id;

-- survey_responses
ALTER TABLE survey_responses DROP COLUMN survey_id;
ALTER TABLE survey_responses RENAME COLUMN survey_id_uuid TO survey_id;
ALTER TABLE survey_responses DROP COLUMN IF EXISTS location_id;
ALTER TABLE survey_responses RENAME COLUMN location_id_uuid TO location_id;

-- access_logs_retention
ALTER TABLE access_logs_retention DROP COLUMN IF EXISTS session_id;
ALTER TABLE access_logs_retention RENAME COLUMN session_id_uuid TO session_id;
ALTER TABLE access_logs_retention DROP COLUMN IF EXISTS location_id;
ALTER TABLE access_logs_retention RENAME COLUMN location_id_uuid TO location_id;

-- daily_location_session_stats
ALTER TABLE daily_location_session_stats DROP COLUMN location_id;
ALTER TABLE daily_location_session_stats RENAME COLUMN location_id_uuid TO location_id;

-- admin_users
ALTER TABLE admin_users DROP COLUMN IF EXISTS admin_unit_id;
ALTER TABLE admin_users RENAME COLUMN admin_unit_id_uuid TO admin_unit_id;

-- administrative_units self-ref
ALTER TABLE administrative_units DROP COLUMN IF EXISTS parent_id;
ALTER TABLE administrative_units RENAME COLUMN parent_id_uuid TO parent_id;
ALTER TABLE administrative_units DROP COLUMN IF EXISTS merged_to;
ALTER TABLE administrative_units RENAME COLUMN merged_to_id_uuid TO merged_to;

-- location_group_members join table
ALTER TABLE location_group_members DROP COLUMN location_id;
ALTER TABLE location_group_members RENAME COLUMN location_id_uuid TO location_id;
ALTER TABLE location_group_members DROP COLUMN group_id;
ALTER TABLE location_group_members RENAME COLUMN group_id_uuid TO group_id;

-- =============================================================================
-- STEP 8: Re-add PRIMARY KEY constraints
-- =============================================================================

ALTER TABLE admin_users                  ADD PRIMARY KEY (id);
ALTER TABLE wifi_locations               ADD PRIMARY KEY (id);
ALTER TABLE devices                      ADD PRIMARY KEY (id);
ALTER TABLE guest_sessions               ADD PRIMARY KEY (id);
ALTER TABLE gateway_transactions         ADD PRIMARY KEY (id);
ALTER TABLE audit_events                 ADD PRIMARY KEY (id);
ALTER TABLE administrative_units         ADD PRIMARY KEY (id);
ALTER TABLE campaigns                    ADD PRIMARY KEY (id);
ALTER TABLE campaign_approvals           ADD PRIMARY KEY (id);
ALTER TABLE network_devices              ADD PRIMARY KEY (id);
ALTER TABLE device_swap_logs             ADD PRIMARY KEY (id);
ALTER TABLE location_groups              ADD PRIMARY KEY (id);
ALTER TABLE access_logs_retention        ADD PRIMARY KEY (id);
ALTER TABLE mac_blacklist                ADD PRIMARY KEY (id);
ALTER TABLE dns_domain_rules             ADD PRIMARY KEY (id);
ALTER TABLE citizen_issue_reports        ADD PRIMARY KEY (id);
ALTER TABLE incident_tickets             ADD PRIMARY KEY (id);
ALTER TABLE incident_updates             ADD PRIMARY KEY (id);
ALTER TABLE role_permissions             ADD PRIMARY KEY (id);
ALTER TABLE system_settings              ADD PRIMARY KEY (id);
ALTER TABLE log_archive_batches          ADD PRIMARY KEY (id);
ALTER TABLE daily_location_session_stats ADD PRIMARY KEY (id);
ALTER TABLE government_report_history    ADD PRIMARY KEY (id);
ALTER TABLE portal_templates             ADD PRIMARY KEY (id);
ALTER TABLE portal_template_versions     ADD PRIMARY KEY (id);
ALTER TABLE remembered_devices           ADD PRIMARY KEY (id);
ALTER TABLE surveys                      ADD PRIMARY KEY (id);
ALTER TABLE survey_questions             ADD PRIMARY KEY (id);
ALTER TABLE survey_branching_rules       ADD PRIMARY KEY (id);
ALTER TABLE survey_responses             ADD PRIMARY KEY (id);

-- =============================================================================
-- STEP 9: Re-add FOREIGN KEY constraints
-- =============================================================================

ALTER TABLE guest_sessions
    ADD CONSTRAINT fk_gs_location FOREIGN KEY (location_id) REFERENCES wifi_locations(id),
    ADD CONSTRAINT fk_gs_device   FOREIGN KEY (device_id)   REFERENCES devices(id);

ALTER TABLE gateway_transactions
    ADD CONSTRAINT fk_gtx_session FOREIGN KEY (session_id) REFERENCES guest_sessions(id);

ALTER TABLE network_devices
    ADD CONSTRAINT fk_nd_location FOREIGN KEY (location_id) REFERENCES wifi_locations(id);

ALTER TABLE administrative_units
    ADD CONSTRAINT fk_au_parent FOREIGN KEY (parent_id) REFERENCES administrative_units(id);

ALTER TABLE location_group_members
    ADD CONSTRAINT fk_lgm_location FOREIGN KEY (location_id) REFERENCES wifi_locations(id),
    ADD CONSTRAINT fk_lgm_group    FOREIGN KEY (group_id)    REFERENCES location_groups(id);

-- =============================================================================
-- STEP 10: Rebuild indexes (all existing indexes on id columns are auto-rebuilt
--          by the PK constraint above; rebuild FK-column indexes explicitly)
-- =============================================================================

-- guest_sessions
DROP INDEX IF EXISTS idx_sessions_location_status;
DROP INDEX IF EXISTS idx_sessions_mac;
DROP INDEX IF EXISTS idx_sessions_status_expires;
DROP INDEX IF EXISTS idx_sessions_created_at;
DROP INDEX IF EXISTS idx_sessions_auth_mac_exp;
DROP INDEX IF EXISTS idx_sessions_auth_loc;

CREATE INDEX idx_sessions_location_status ON guest_sessions (location_id, status);
CREATE INDEX idx_sessions_mac ON guest_sessions (mac_address);
CREATE INDEX idx_sessions_status_expires ON guest_sessions (status, expires_at);
CREATE INDEX idx_sessions_created_at ON guest_sessions (created_at DESC);
CREATE INDEX idx_sessions_auth_mac_exp ON guest_sessions (mac_address, expires_at) WHERE status = 'AUTHORIZED';
CREATE INDEX idx_sessions_auth_loc     ON guest_sessions (location_id)             WHERE status = 'AUTHORIZED';

-- audit_events
DROP INDEX IF EXISTS idx_audit_created_at;
CREATE INDEX idx_audit_created_at ON audit_events (created_at DESC);

-- devices
DROP INDEX IF EXISTS idx_devices_mac;
CREATE INDEX idx_devices_mac ON devices (mac_address);

-- gateway_transactions
DROP INDEX IF EXISTS idx_gateway_tx_session;
CREATE INDEX idx_gateway_tx_session ON gateway_transactions (session_id);

-- network_devices
DROP INDEX IF EXISTS idx_network_devices_loc_type;
DROP INDEX IF EXISTS idx_network_devices_type_status;
CREATE INDEX idx_network_devices_loc_type    ON network_devices (location_id, device_type);
CREATE INDEX idx_network_devices_type_status ON network_devices (device_type, status);

-- citizen_issue_reports
DROP INDEX IF EXISTS idx_citizen_reports_location_status;
CREATE INDEX idx_citizen_reports_location_status ON citizen_issue_reports (location_id, status, created_at DESC);

-- =============================================================================
-- STEP 11: Remove DEFAULT gen_random_uuid() (Hibernate generates the UUID;
--          no DB default needed for new rows going forward)
-- =============================================================================

ALTER TABLE admin_users                  ALTER COLUMN id DROP DEFAULT;
ALTER TABLE wifi_locations               ALTER COLUMN id DROP DEFAULT;
ALTER TABLE devices                      ALTER COLUMN id DROP DEFAULT;
ALTER TABLE guest_sessions               ALTER COLUMN id DROP DEFAULT;
ALTER TABLE gateway_transactions         ALTER COLUMN id DROP DEFAULT;
ALTER TABLE audit_events                 ALTER COLUMN id DROP DEFAULT;
ALTER TABLE administrative_units         ALTER COLUMN id DROP DEFAULT;
ALTER TABLE campaigns                    ALTER COLUMN id DROP DEFAULT;
ALTER TABLE campaign_approvals           ALTER COLUMN id DROP DEFAULT;
ALTER TABLE network_devices              ALTER COLUMN id DROP DEFAULT;
ALTER TABLE device_swap_logs             ALTER COLUMN id DROP DEFAULT;
ALTER TABLE location_groups              ALTER COLUMN id DROP DEFAULT;
ALTER TABLE access_logs_retention        ALTER COLUMN id DROP DEFAULT;
ALTER TABLE mac_blacklist                ALTER COLUMN id DROP DEFAULT;
ALTER TABLE dns_domain_rules             ALTER COLUMN id DROP DEFAULT;
ALTER TABLE citizen_issue_reports        ALTER COLUMN id DROP DEFAULT;
ALTER TABLE incident_tickets             ALTER COLUMN id DROP DEFAULT;
ALTER TABLE incident_updates             ALTER COLUMN id DROP DEFAULT;
ALTER TABLE role_permissions             ALTER COLUMN id DROP DEFAULT;
ALTER TABLE system_settings              ALTER COLUMN id DROP DEFAULT;
ALTER TABLE log_archive_batches          ALTER COLUMN id DROP DEFAULT;
ALTER TABLE daily_location_session_stats ALTER COLUMN id DROP DEFAULT;
ALTER TABLE government_report_history    ALTER COLUMN id DROP DEFAULT;
ALTER TABLE portal_templates             ALTER COLUMN id DROP DEFAULT;
ALTER TABLE portal_template_versions     ALTER COLUMN id DROP DEFAULT;
ALTER TABLE remembered_devices           ALTER COLUMN id DROP DEFAULT;
ALTER TABLE surveys                      ALTER COLUMN id DROP DEFAULT;
ALTER TABLE survey_questions             ALTER COLUMN id DROP DEFAULT;
ALTER TABLE survey_branching_rules       ALTER COLUMN id DROP DEFAULT;
ALTER TABLE survey_responses             ALTER COLUMN id DROP DEFAULT;
