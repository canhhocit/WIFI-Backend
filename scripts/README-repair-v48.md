# Hướng dẫn Repair V48 trên DC Server

## Triệu chứng

Jenkins build #102 fail khi deploy lên DC:

```
ERROR: duplicate key value violates unique constraint "gateway_transactions_pkey"
Detail: Key (id)=(3868) already exists.
Statement: UPDATE gateway_transactions SET id_uuid = gen_random_uuid() WHERE id_uuid IS NULL
```

## Nguyên nhân

V48 đã chạy 1 phần trên DB (một lần deploy trước), bị interrupted/timeout.
Flyway đánh dấu V48 = `success = FALSE` trong `flyway_schema_history`.
Lần deploy #102 Flyway chạy lại V48 từ đầu → gặp trạng thái không nhất quán.

## Các bước fix

### Bước 1: Chạy diagnostic script

```bash
psql -h <DC_DB_HOST> -U <DB_USER> -d <DB_NAME> -f scripts/diagnose-dc-db.sql
```

Chú ý output:
- **Flyway status**: V48 `success = false` hay `true`?
- **Kiểu id**: `gateway_transactions.id` đang là `bigint` hay `uuid`?
- **Cột id_uuid**: có tồn tại không?
- **Duplicates**: có row duplicate id không?

### Bước 2a: Nếu `id` vẫn là BIGINT và có cột `id_uuid` (partial run)

Mở file `scripts/repair-v48-dc.sql`, uncomment phần **BƯỚC 2 (CASE A)**, rồi chạy:

```bash
psql -h <DC_DB_HOST> -U <DB_USER> -d <DB_NAME> -f scripts/repair-v48-dc.sql
```

Script sẽ:
- Drop tất cả `id_uuid` columns đã add
- Xóa record V48 failed khỏi `flyway_schema_history`
- DB trở về trạng thái clean như trước khi V48 chạy

Sau đó deploy lại bình thường → V48 sẽ chạy sạch.

### Bước 2b: Nếu `id` đã là UUID (migration gần xong)

Mở file `scripts/repair-v48-dc.sql`, uncomment phần **BƯỚC 3 (CASE B)**, rồi chạy:

```bash
psql -h <DC_DB_HOST> -U <DB_USER> -d <DB_NAME> -f scripts/repair-v48-dc.sql
```

Script sẽ:
- Update Flyway để đánh dấu V48 = success
- App sẽ start bình thường

### Bước 3: Deploy lại

Trigger lại Jenkins build sau khi repair xong.

## Lưu ý

- Luôn backup DB trước khi chạy repair (Jenkins pipeline đã làm bước này tự động).
- Chạy diagnostic trước, đừng chạy repair mù.
- Nếu có duplicates trong query số 3 của diagnostic → cần điều tra thêm trước khi repair.
