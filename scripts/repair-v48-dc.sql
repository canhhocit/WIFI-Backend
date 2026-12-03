-- =============================================================================
-- V48 REPAIR SCRIPT - Chạy trực tiếp trên DC PostgreSQL trước khi deploy lại
-- Mục đích: Xác định trạng thái DB và repair để V48 có thể chạy clean
--
-- CÁCH DÙNG:
--   psql -h <DB_HOST> -U <DB_USER> -d <DB_NAME> -f repair-v48-dc.sql
--
-- Script này KHÔNG phá dữ liệu. Nó chỉ:
--   1. Kiểm tra trạng thái hiện tại
--   2. Xóa partial V48 work (các cột id_uuid đã add)
--   3. Xóa record failed trong flyway_schema_history
-- Sau đó deploy lại bình thường.
-- =============================================================================

BEGIN;

-- ============================================================
-- BƯỚC 1: Kiểm tra trạng thái
-- ============================================================

-- Kiểm tra kiểu dữ liệu của cột id trong gateway_transactions
DO $$
DECLARE
    id_type text;
    has_id_uuid boolean;
    flyway_status text;
BEGIN
    -- Kiểm tra kiểu id
    SELECT data_type INTO id_type
    FROM information_schema.columns
    WHERE table_name = 'gateway_transactions' AND column_name = 'id';

    -- Kiểm tra có cột id_uuid không
    SELECT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'gateway_transactions' AND column_name = 'id_uuid'
    ) INTO has_id_uuid;

    -- Kiểm tra Flyway status
    SELECT success::text INTO flyway_status
    FROM flyway_schema_history
    WHERE version = '48'
    ORDER BY installed_rank DESC
    LIMIT 1;

    RAISE NOTICE '=== TRẠNG THÁI DB ===';
    RAISE NOTICE 'gateway_transactions.id type: %', id_type;
    RAISE NOTICE 'gateway_transactions có cột id_uuid: %', has_id_uuid;
    RAISE NOTICE 'Flyway V48 success: %', COALESCE(flyway_status, 'KHÔNG TỒN TẠI');

    IF id_type = 'uuid' THEN
        RAISE NOTICE 'CASE B: V48 đã chạy gần xong, id đã là UUID';
    ELSIF has_id_uuid THEN
        RAISE NOTICE 'CASE A: V48 chạy dở - id vẫn BIGINT, có cột id_uuid';
    ELSE
        RAISE NOTICE 'CASE CLEAN: DB sạch, V48 chưa chạy gì';
    END IF;
END $$;

ROLLBACK;

-- ============================================================
-- BƯỚC 2: REPAIR - chỉ chạy nếu trạng thái là CASE A
-- (id vẫn BIGINT, có cột id_uuid từ partial run)
-- Uncomment phần dưới và chạy lại nếu cần
-- ============================================================

/*
BEGIN;

-- Xóa tất cả các cột id_uuid đã được add bởi V48 STEP 1 (nếu id vẫn là BIGINT)
DO $$
DECLARE
    id_type text;
BEGIN
    SELECT data_type INTO id_type
    FROM information_schema.columns
    WHERE table_name = 'gateway_transactions' AND column_name = 'id';

    IF id_type != 'bigint' THEN
        RAISE EXCEPTION 'DỪNG LẠI: gateway_transactions.id không phải BIGINT (là %). Không cần chạy CASE A repair.', id_type;
    END IF;
END $$;

-- Drop id_uuid columns (IF EXISTS để idempotent)
ALTER TABLE admin_users                  DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE wifi_locations               DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE devices                      DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE guest_sessions               DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE gateway_transactions         DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE audit_events                 DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE administrative_units         DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE campaigns                    DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE campaign_approvals           DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE network_devices              DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE device_swap_logs             DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE location_groups              DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE access_logs_retention        DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE mac_blacklist                DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE dns_domain_rules             DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE citizen_issue_reports        DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE incident_tickets             DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE incident_updates             DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE role_permissions             DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE system_settings              DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE log_archive_batches          DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE daily_location_session_stats DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE government_report_history    DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE portal_templates             DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE portal_template_versions     DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE remembered_devices           DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE surveys                      DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE survey_questions             DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE survey_branching_rules       DROP COLUMN IF EXISTS id_uuid;
ALTER TABLE survey_responses             DROP COLUMN IF EXISTS id_uuid;

-- Drop FK UUID columns (nếu đã được add)
ALTER TABLE guest_sessions         DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE guest_sessions         DROP COLUMN IF EXISTS device_id_uuid;
ALTER TABLE gateway_transactions   DROP COLUMN IF EXISTS session_id_uuid;
ALTER TABLE network_devices        DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE device_swap_logs       DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE device_swap_logs       DROP COLUMN IF EXISTS old_device_id_uuid;
ALTER TABLE device_swap_logs       DROP COLUMN IF EXISTS new_device_id_uuid;
ALTER TABLE campaigns              DROP COLUMN IF EXISTS target_admin_unit_id_uuid;
ALTER TABLE campaigns              DROP COLUMN IF EXISTS target_location_id_uuid;
ALTER TABLE campaign_approvals     DROP COLUMN IF EXISTS campaign_id_uuid;
ALTER TABLE citizen_issue_reports  DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE citizen_issue_reports  DROP COLUMN IF EXISTS incident_ticket_id_uuid;
ALTER TABLE incident_tickets       DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE incident_tickets       DROP COLUMN IF EXISTS device_id_uuid;
ALTER TABLE incident_updates       DROP COLUMN IF EXISTS ticket_id_uuid;
ALTER TABLE portal_template_versions DROP COLUMN IF EXISTS template_id_uuid;
ALTER TABLE surveys                DROP COLUMN IF EXISTS campaign_id_uuid;
ALTER TABLE survey_questions       DROP COLUMN IF EXISTS survey_id_uuid;
ALTER TABLE survey_branching_rules DROP COLUMN IF EXISTS question_id_uuid;
ALTER TABLE survey_branching_rules DROP COLUMN IF EXISTS next_question_id_uuid;
ALTER TABLE survey_responses       DROP COLUMN IF EXISTS survey_id_uuid;
ALTER TABLE survey_responses       DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE access_logs_retention  DROP COLUMN IF EXISTS session_id_uuid;
ALTER TABLE access_logs_retention  DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE daily_location_session_stats DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE admin_users            DROP COLUMN IF EXISTS admin_unit_id_uuid;
ALTER TABLE location_group_members DROP COLUMN IF EXISTS location_id_uuid;
ALTER TABLE location_group_members DROP COLUMN IF EXISTS group_id_uuid;
ALTER TABLE administrative_units   DROP COLUMN IF EXISTS parent_id_uuid;
ALTER TABLE administrative_units   DROP COLUMN IF EXISTS merged_to_id_uuid;

-- Xóa record failed của V48 khỏi flyway_schema_history
DELETE FROM flyway_schema_history WHERE version = '48';

RAISE NOTICE 'REPAIR CASE A hoàn tất. Deploy lại bình thường.';

COMMIT;
*/

-- ============================================================
-- BƯỚC 3: REPAIR CASE B - nếu id ĐÃ là UUID nhưng V48 vẫn failed
-- Uncomment nếu cần
-- ============================================================

/*
BEGIN;

DO $$
DECLARE
    id_type text;
BEGIN
    SELECT data_type INTO id_type
    FROM information_schema.columns
    WHERE table_name = 'gateway_transactions' AND column_name = 'id';

    IF id_type != 'uuid' THEN
        RAISE EXCEPTION 'DỪNG LẠI: gateway_transactions.id không phải UUID (là %). Không dùng CASE B.', id_type;
    END IF;
END $$;

-- Đánh dấu V48 là thành công (các bảng đã migrate xong)
UPDATE flyway_schema_history
   SET success = TRUE
 WHERE version = '48';

-- Nếu chưa có record V48, insert thủ công:
-- INSERT INTO flyway_schema_history
--   (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success)
-- VALUES (
--   (SELECT MAX(installed_rank)+1 FROM flyway_schema_history),
--   '48', 'migrate ids from bigint to uuid', 'SQL',
--   'V48__migrate_ids_from_bigint_to_uuid.sql',
--   0,  -- checksum tạm, Flyway sẽ verify sau
--   current_user, now(), 0, TRUE
-- );

RAISE NOTICE 'REPAIR CASE B hoàn tất.';
COMMIT;
*/
