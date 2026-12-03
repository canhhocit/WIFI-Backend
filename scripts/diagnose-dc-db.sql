-- =============================================================================
-- DIAGNOSTIC SCRIPT - Chạy trước để hiểu trạng thái DB
-- psql -h <DB_HOST> -U <DB_USER> -d <DB_NAME> -f diagnose-dc-db.sql
-- =============================================================================

-- 1. Trạng thái Flyway
SELECT version, description, success, installed_on
FROM flyway_schema_history
ORDER BY installed_rank DESC
LIMIT 10;

-- 2. Kiểu dữ liệu cột id của các bảng quan trọng
SELECT table_name, column_name, data_type, column_default
FROM information_schema.columns
WHERE table_name IN (
    'gateway_transactions', 'guest_sessions', 'wifi_locations',
    'devices', 'admin_users', 'campaigns'
)
AND column_name IN ('id', 'id_uuid')
ORDER BY table_name, column_name;

-- 3. Kiểm tra duplicate id trong gateway_transactions
SELECT id, COUNT(*) as cnt
FROM gateway_transactions
GROUP BY id
HAVING COUNT(*) > 1
LIMIT 20;

-- 4. Kiểm tra xem có cột id_uuid không
SELECT table_name, column_name
FROM information_schema.columns
WHERE column_name = 'id_uuid'
ORDER BY table_name;

-- 5. Constraints hiện tại trên gateway_transactions
SELECT constraint_name, constraint_type
FROM information_schema.table_constraints
WHERE table_name = 'gateway_transactions';

-- 6. Rules trên gateway_transactions (nếu có)
SELECT rulename, event, definition
FROM pg_rules
WHERE tablename = 'gateway_transactions';

-- 7. Triggers trên gateway_transactions (nếu có)
SELECT trigger_name, event_manipulation, action_statement
FROM information_schema.triggers
WHERE event_object_table = 'gateway_transactions';

-- 8. Số rows trong gateway_transactions
SELECT COUNT(*) as total_rows,
       COUNT(CASE WHEN id_uuid IS NULL THEN 1 END) as null_id_uuid_rows
FROM gateway_transactions;
-- Nếu báo lỗi "column id_uuid does not exist" → V48 chưa chạy gì hoặc đã hoàn thành
