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

ALTER TABLE admin_users           ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE wifi_locations         ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE devices                ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE guest_sessions         ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE gateway_transactions   ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE audit_events           ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE administrative_units   ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE campaigns              ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE campaign_approvals     ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE network_devices        ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE device_swap_logs       ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE location_groups        ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE access_logs_retention  ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE mac_blacklist          ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE dns_domain_rules       ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE citizen_issue_reports  ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE incident_tickets       ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE incident_updates       ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE role_permissions       ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE system_settings        ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE log_archive_batches    ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE daily_location_session_stats ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE government_report_history    ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE portal_templates             ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE portal_template_versions     ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE remembered_devices           ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE surveys                      ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE survey_questions             ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE survey_branching_rules       ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE survey_responses             ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE device_telemetry_metrics     ADD COLUMN IF NOT EXISTS id_uuid UUID;
ALTER TABLE alert_rules                  ADD COLUMN IF NOT EXISTS id_uuid UUID;

-- =============================================================================
-- STEP 1b-pre: Drop ALL FK constraints first (they block PK drops),
--              then drop all PK constraints with CASCADE.
--              Must be done before bulk UPDATE to avoid identity-sequence conflicts.
--              All constraints are re-added in STEP 8 and STEP 9.
-- =============================================================================

-- Drop ALL FK constraints that reference any PK we are about to drop
-- guest_sessions FKs
ALTER TABLE guest_sessions         DROP CONSTRAINT IF EXISTS guest_sessions_location_id_fkey;
ALTER TABLE guest_sessions         DROP CONSTRAINT IF EXISTS guest_sessions_device_id_fkey;
-- gateway_transactions FKs
ALTER TABLE gateway_transactions   DROP CONSTRAINT IF EXISTS gateway_transactions_session_id_fkey;
-- network_devices FKs
ALTER TABLE network_devices        DROP CONSTRAINT IF EXISTS network_devices_location_id_fkey;
-- device_swap_logs FKs
ALTER TABLE device_swap_logs       DROP CONSTRAINT IF EXISTS device_swap_logs_location_id_fkey;
ALTER TABLE device_swap_logs       DROP CONSTRAINT IF EXISTS device_swap_logs_old_device_id_fkey;
ALTER TABLE device_swap_logs       DROP CONSTRAINT IF EXISTS device_swap_logs_new_device_id_fkey;
-- device_telemetry_metrics FKs (bảng này bị bỏ sót trong phiên bản V48 trước)
ALTER TABLE device_telemetry_metrics DROP CONSTRAINT IF EXISTS device_telemetry_metrics_device_id_fkey;
ALTER TABLE device_telemetry_metrics DROP CONSTRAINT IF EXISTS device_telemetry_metrics_location_id_fkey;
-- campaigns FKs
ALTER TABLE campaigns              DROP CONSTRAINT IF EXISTS campaigns_target_location_id_fkey;
ALTER TABLE campaigns              DROP CONSTRAINT IF EXISTS campaigns_target_admin_unit_id_fkey;
-- campaign_approvals FKs
ALTER TABLE campaign_approvals     DROP CONSTRAINT IF EXISTS campaign_approvals_campaign_id_fkey;
-- surveys FKs
ALTER TABLE surveys                DROP CONSTRAINT IF EXISTS surveys_campaign_id_fkey;
-- survey_questions FKs
ALTER TABLE survey_questions       DROP CONSTRAINT IF EXISTS survey_questions_survey_id_fkey;
-- survey_branching_rules FKs
ALTER TABLE survey_branching_rules DROP CONSTRAINT IF EXISTS survey_branching_rules_question_id_fkey;
ALTER TABLE survey_branching_rules DROP CONSTRAINT IF EXISTS survey_branching_rules_next_question_id_fkey;
-- survey_responses FKs
ALTER TABLE survey_responses       DROP CONSTRAINT IF EXISTS survey_responses_survey_id_fkey;
ALTER TABLE survey_responses       DROP CONSTRAINT IF EXISTS survey_responses_location_id_fkey;
-- citizen_issue_reports FKs
ALTER TABLE citizen_issue_reports  DROP CONSTRAINT IF EXISTS citizen_issue_reports_location_id_fkey;
ALTER TABLE citizen_issue_reports  DROP CONSTRAINT IF EXISTS citizen_issue_reports_incident_ticket_id_fkey;
-- incident_tickets FKs
ALTER TABLE incident_tickets       DROP CONSTRAINT IF EXISTS incident_tickets_location_id_fkey;
ALTER TABLE incident_tickets       DROP CONSTRAINT IF EXISTS incident_tickets_device_id_fkey;
-- incident_updates FKs
ALTER TABLE incident_updates       DROP CONSTRAINT IF EXISTS incident_updates_ticket_id_fkey;
-- portal_template_versions FKs
ALTER TABLE portal_template_versions DROP CONSTRAINT IF EXISTS portal_template_versions_template_id_fkey;
-- access_logs_retention FKs
ALTER TABLE access_logs_retention  DROP CONSTRAINT IF EXISTS access_logs_retention_session_id_fkey;
ALTER TABLE access_logs_retention  DROP CONSTRAINT IF EXISTS access_logs_retention_location_id_fkey;
-- daily_location_session_stats FKs
ALTER TABLE daily_location_session_stats DROP CONSTRAINT IF EXISTS daily_location_session_stats_location_id_fkey;
-- admin_users FKs
ALTER TABLE admin_users            DROP CONSTRAINT IF EXISTS admin_users_admin_unit_id_fkey;
-- location_group_members FKs
ALTER TABLE location_group_members DROP CONSTRAINT IF EXISTS fk_group_member_location;
ALTER TABLE location_group_members DROP CONSTRAINT IF EXISTS fk_group_member_group;
ALTER TABLE location_group_members DROP CONSTRAINT IF EXISTS fk_lgm_location;
ALTER TABLE location_group_members DROP CONSTRAINT IF EXISTS fk_lgm_group;
-- administrative_units self-ref FKs
ALTER TABLE administrative_units   DROP CONSTRAINT IF EXISTS fk_au_parent;
ALTER TABLE administrative_units   DROP CONSTRAINT IF EXISTS administrative_units_parent_id_fkey;
ALTER TABLE administrative_units   DROP CONSTRAINT IF EXISTS administrative_units_merged_to_id_fkey;
-- wifi_locations FK to administrative_units
ALTER TABLE wifi_locations         DROP CONSTRAINT IF EXISTS wifi_locations_admin_unit_id_fkey;

-- Now drop all PK constraints using CASCADE to catch any remaining dependents
ALTER TABLE admin_users                  DROP CONSTRAINT IF EXISTS admin_users_pkey CASCADE;
ALTER TABLE wifi_locations               DROP CONSTRAINT IF EXISTS wifi_locations_pkey CASCADE;
ALTER TABLE devices                      DROP CONSTRAINT IF EXISTS devices_pkey CASCADE;
ALTER TABLE guest_sessions               DROP CONSTRAINT IF EXISTS guest_sessions_pkey CASCADE;
ALTER TABLE gateway_transactions         DROP CONSTRAINT IF EXISTS gateway_transactions_pkey CASCADE;
ALTER TABLE audit_events                 DROP CONSTRAINT IF EXISTS audit_events_pkey CASCADE;
ALTER TABLE administrative_units         DROP CONSTRAINT IF EXISTS administrative_units_pkey CASCADE;
ALTER TABLE campaigns                    DROP CONSTRAINT IF EXISTS campaigns_pkey CASCADE;
ALTER TABLE campaign_approvals           DROP CONSTRAINT IF EXISTS campaign_approvals_pkey CASCADE;
ALTER TABLE network_devices              DROP CONSTRAINT IF EXISTS network_devices_pkey CASCADE;
ALTER TABLE device_swap_logs             DROP CONSTRAINT IF EXISTS device_swap_logs_pkey CASCADE;
ALTER TABLE location_groups              DROP CONSTRAINT IF EXISTS location_groups_pkey CASCADE;
ALTER TABLE access_logs_retention        DROP CONSTRAINT IF EXISTS access_logs_retention_pkey CASCADE;
ALTER TABLE mac_blacklist                DROP CONSTRAINT IF EXISTS mac_blacklist_pkey CASCADE;
ALTER TABLE dns_domain_rules             DROP CONSTRAINT IF EXISTS dns_domain_rules_pkey CASCADE;
ALTER TABLE citizen_issue_reports        DROP CONSTRAINT IF EXISTS citizen_issue_reports_pkey CASCADE;
ALTER TABLE incident_tickets             DROP CONSTRAINT IF EXISTS incident_tickets_pkey CASCADE;
ALTER TABLE incident_updates             DROP CONSTRAINT IF EXISTS incident_updates_pkey CASCADE;
ALTER TABLE role_permissions             DROP CONSTRAINT IF EXISTS role_permissions_pkey CASCADE;
ALTER TABLE system_settings              DROP CONSTRAINT IF EXISTS system_settings_pkey CASCADE;
ALTER TABLE log_archive_batches          DROP CONSTRAINT IF EXISTS log_archive_batches_pkey CASCADE;
ALTER TABLE daily_location_session_stats DROP CONSTRAINT IF EXISTS daily_location_session_stats_pkey CASCADE;
ALTER TABLE government_report_history    DROP CONSTRAINT IF EXISTS government_report_history_pkey CASCADE;
ALTER TABLE portal_templates             DROP CONSTRAINT IF EXISTS portal_templates_pkey CASCADE;
ALTER TABLE portal_template_versions     DROP CONSTRAINT IF EXISTS portal_template_versions_pkey CASCADE;
ALTER TABLE remembered_devices           DROP CONSTRAINT IF EXISTS remembered_devices_pkey CASCADE;
ALTER TABLE surveys                      DROP CONSTRAINT IF EXISTS surveys_pkey CASCADE;
ALTER TABLE survey_questions             DROP CONSTRAINT IF EXISTS survey_questions_pkey CASCADE;
ALTER TABLE survey_branching_rules       DROP CONSTRAINT IF EXISTS survey_branching_rules_pkey CASCADE;
ALTER TABLE survey_responses             DROP CONSTRAINT IF EXISTS survey_responses_pkey CASCADE;
ALTER TABLE device_telemetry_metrics     DROP CONSTRAINT IF EXISTS device_telemetry_metrics_pkey CASCADE;
ALTER TABLE alert_rules                  DROP CONSTRAINT IF EXISTS alert_rules_pkey CASCADE;

-- =============================================================================
-- STEP 1b: Populate id_uuid + enforce NOT NULL (2-phase: add nullable, fill, then
--          set NOT NULL — avoids full table rewrite that revalidates indexes)
-- =============================================================================

UPDATE admin_users                  SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE wifi_locations               SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE devices                      SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE guest_sessions               SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE gateway_transactions         SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE audit_events                 SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE administrative_units         SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE campaigns                    SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE campaign_approvals           SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE network_devices             SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE device_swap_logs             SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE location_groups              SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE access_logs_retention        SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE mac_blacklist                SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE dns_domain_rules             SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE citizen_issue_reports        SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE incident_tickets             SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE incident_updates            SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE role_permissions             SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE system_settings              SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE log_archive_batches          SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE daily_location_session_stats SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE government_report_history    SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE portal_templates             SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE portal_template_versions     SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE remembered_devices           SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE surveys                      SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE survey_questions             SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE survey_branching_rules       SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE survey_responses             SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE device_telemetry_metrics     SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;
UPDATE alert_rules                  SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL;

ALTER TABLE admin_users                  ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE wifi_locations               ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE devices                      ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE guest_sessions               ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE gateway_transactions         ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE audit_events                 ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE administrative_units         ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE campaigns                    ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE campaign_approvals           ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE network_devices              ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE device_swap_logs             ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE location_groups              ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE access_logs_retention        ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE mac_blacklist                ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE dns_domain_rules             ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE citizen_issue_reports        ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE incident_tickets             ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE incident_updates             ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE role_permissions             ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE system_settings              ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE log_archive_batches          ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE daily_location_session_stats ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE government_report_history    ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE portal_templates             ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE portal_template_versions     ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE remembered_devices           ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE surveys                      ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE survey_questions             ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE survey_branching_rules       ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE survey_responses             ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE device_telemetry_metrics     ALTER COLUMN id_uuid SET NOT NULL;
ALTER TABLE alert_rules                  ALTER COLUMN id_uuid SET NOT NULL;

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

-- wifi_locations
ALTER TABLE wifi_locations ADD COLUMN IF NOT EXISTS admin_unit_id_uuid UUID;

-- device_telemetry_metrics (bảng bị bỏ sót - thêm vào)
ALTER TABLE device_telemetry_metrics ADD COLUMN IF NOT EXISTS device_id_uuid   UUID;
ALTER TABLE device_telemetry_metrics ADD COLUMN IF NOT EXISTS location_id_uuid UUID;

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

-- device_telemetry_metrics FK (bảng bị bỏ sót - thêm vào)
UPDATE device_telemetry_metrics dtm
   SET device_id_uuid = nd.id_uuid
  FROM network_devices nd
 WHERE dtm.device_id = nd.id;

UPDATE device_telemetry_metrics dtm
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE dtm.location_id = wl.id;

-- device_swap_logs FK
UPDATE device_swap_logs dsl
   SET location_id_uuid = wl.id_uuid
  FROM wifi_locations wl
 WHERE dsl.location_id = wl.id;

UPDATE device_swap_logs dsl
   SET old_device_id_uuid = nd.id_uuid
  FROM network_devices nd
 WHERE dsl.old_device_id = nd.id;

UPDATE device_swap_logs dsl
   SET new_device_id_uuid = nd.id_uuid
  FROM network_devices nd
 WHERE dsl.new_device_id = nd.id;

-- wifi_locations FK
UPDATE wifi_locations wl
   SET admin_unit_id_uuid = au.id_uuid
  FROM administrative_units au
 WHERE wl.admin_unit_id = au.id;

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
 WHERE child.merged_to_id = target.id;

-- =============================================================================
-- STEP 6: Drop old BIGINT id columns, rename UUID columns to id
-- (PK and FK constraints already dropped in STEP 1b-pre above)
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
ALTER TABLE device_telemetry_metrics     DROP COLUMN id; ALTER TABLE device_telemetry_metrics     RENAME COLUMN id_uuid TO id;
ALTER TABLE alert_rules                  DROP COLUMN id; ALTER TABLE alert_rules                  RENAME COLUMN id_uuid TO id;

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

-- wifi_locations
ALTER TABLE wifi_locations DROP COLUMN IF EXISTS admin_unit_id;
ALTER TABLE wifi_locations RENAME COLUMN admin_unit_id_uuid TO admin_unit_id;

-- device_telemetry_metrics (bảng bị bỏ sót - thêm vào)
ALTER TABLE device_telemetry_metrics DROP COLUMN IF EXISTS device_id;
ALTER TABLE device_telemetry_metrics RENAME COLUMN device_id_uuid TO device_id;
ALTER TABLE device_telemetry_metrics DROP COLUMN IF EXISTS location_id;
ALTER TABLE device_telemetry_metrics RENAME COLUMN location_id_uuid TO location_id;

-- device_swap_logs
ALTER TABLE device_swap_logs DROP COLUMN location_id;
ALTER TABLE device_swap_logs RENAME COLUMN location_id_uuid TO location_id;
ALTER TABLE device_swap_logs DROP COLUMN old_device_id;
ALTER TABLE device_swap_logs RENAME COLUMN old_device_id_uuid TO old_device_id;
ALTER TABLE device_swap_logs DROP COLUMN new_device_id;
ALTER TABLE device_swap_logs RENAME COLUMN new_device_id_uuid TO new_device_id;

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
ALTER TABLE administrative_units DROP COLUMN IF EXISTS merged_to_id;
ALTER TABLE administrative_units RENAME COLUMN merged_to_id_uuid TO merged_to_id;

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
ALTER TABLE device_telemetry_metrics     ADD PRIMARY KEY (id);
ALTER TABLE alert_rules                  ADD PRIMARY KEY (id);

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

ALTER TABLE device_telemetry_metrics
    ADD CONSTRAINT fk_dtm_device   FOREIGN KEY (device_id)   REFERENCES network_devices(id),
    ADD CONSTRAINT fk_dtm_location FOREIGN KEY (location_id) REFERENCES wifi_locations(id);

ALTER TABLE device_swap_logs
    ADD CONSTRAINT fk_dsl_location   FOREIGN KEY (location_id)   REFERENCES wifi_locations(id),
    ADD CONSTRAINT fk_dsl_old_device FOREIGN KEY (old_device_id) REFERENCES network_devices(id),
    ADD CONSTRAINT fk_dsl_new_device FOREIGN KEY (new_device_id) REFERENCES network_devices(id);

ALTER TABLE wifi_locations
    ADD CONSTRAINT fk_wl_admin_unit FOREIGN KEY (admin_unit_id) REFERENCES administrative_units(id);

ALTER TABLE admin_users
    ADD CONSTRAINT admin_users_admin_unit_id_fkey FOREIGN KEY (admin_unit_id) REFERENCES administrative_units(id);

ALTER TABLE administrative_units
    ADD CONSTRAINT fk_au_parent FOREIGN KEY (parent_id) REFERENCES administrative_units(id),
    ADD CONSTRAINT administrative_units_merged_to_id_fkey FOREIGN KEY (merged_to_id) REFERENCES administrative_units(id);

ALTER TABLE campaign_approvals
    ADD CONSTRAINT campaign_approvals_campaign_id_fkey FOREIGN KEY (campaign_id) REFERENCES campaigns(id) ON DELETE CASCADE;

ALTER TABLE campaigns
    ADD CONSTRAINT campaigns_target_admin_unit_id_fkey FOREIGN KEY (target_admin_unit_id) REFERENCES administrative_units(id),
    ADD CONSTRAINT campaigns_target_location_id_fkey FOREIGN KEY (target_location_id) REFERENCES wifi_locations(id);

ALTER TABLE citizen_issue_reports
    ADD CONSTRAINT citizen_issue_reports_incident_ticket_id_fkey FOREIGN KEY (incident_ticket_id) REFERENCES incident_tickets(id),
    ADD CONSTRAINT citizen_issue_reports_location_id_fkey FOREIGN KEY (location_id) REFERENCES wifi_locations(id);

ALTER TABLE daily_location_session_stats
    ADD CONSTRAINT daily_location_session_stats_location_id_fkey FOREIGN KEY (location_id) REFERENCES wifi_locations(id);

ALTER TABLE incident_tickets
    ADD CONSTRAINT incident_tickets_device_id_fkey FOREIGN KEY (device_id) REFERENCES network_devices(id),
    ADD CONSTRAINT incident_tickets_location_id_fkey FOREIGN KEY (location_id) REFERENCES wifi_locations(id);

ALTER TABLE incident_updates
    ADD CONSTRAINT incident_updates_ticket_id_fkey FOREIGN KEY (ticket_id) REFERENCES incident_tickets(id);

ALTER TABLE portal_template_versions
    ADD CONSTRAINT fk_portal_template_version FOREIGN KEY (template_id) REFERENCES portal_templates(id) ON DELETE CASCADE;

ALTER TABLE survey_branching_rules
    ADD CONSTRAINT survey_branching_rules_next_question_id_fkey FOREIGN KEY (next_question_id) REFERENCES survey_questions(id),
    ADD CONSTRAINT survey_branching_rules_question_id_fkey FOREIGN KEY (question_id) REFERENCES survey_questions(id);

ALTER TABLE survey_questions
    ADD CONSTRAINT survey_questions_survey_id_fkey FOREIGN KEY (survey_id) REFERENCES surveys(id);

ALTER TABLE survey_responses
    ADD CONSTRAINT survey_responses_location_id_fkey FOREIGN KEY (location_id) REFERENCES wifi_locations(id),
    ADD CONSTRAINT survey_responses_survey_id_fkey FOREIGN KEY (survey_id) REFERENCES surveys(id);

ALTER TABLE surveys
    ADD CONSTRAINT surveys_campaign_id_fkey FOREIGN KEY (campaign_id) REFERENCES campaigns(id) ON DELETE SET NULL;

ALTER TABLE location_group_members
    ADD CONSTRAINT fk_lgm_location FOREIGN KEY (location_id) REFERENCES wifi_locations(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_lgm_group    FOREIGN KEY (group_id)    REFERENCES location_groups(id) ON DELETE CASCADE;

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
ALTER TABLE device_telemetry_metrics     ALTER COLUMN id DROP DEFAULT;
ALTER TABLE alert_rules                  ALTER COLUMN id DROP DEFAULT;
