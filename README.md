# 🌐 Dịch Vụ Backend Lõi — Hệ Thống Wi-Fi Công Cộng TP Hải Phòng

[![Java](https://img.shields.io/badge/Java-17%20LTS-orange.svg?logo=openjdk)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.4-brightgreen.svg?logo=springboot)](https://spring.io/projects/spring-boot)
[![Spring Security](https://img.shields.io/badge/Security-Stateless%20JWT%20%2B%20RBAC-blue.svg?logo=springsecurity)](https://spring.io/projects/spring-security)
[![Redis](https://img.shields.io/badge/Redis-Upstash%20Cloud%20TLS-red.svg?logo=redis)](https://upstash.com/)
[![Database](https://img.shields.io/badge/Database-PostgreSQL%2016-336791.svg?logo=postgresql)](https://www.postgresql.org/)
[![Flyway](https://img.shields.io/badge/Migrations-45%20Versions-c4170c.svg?logo=flyway)](https://flywaydb.org/)
[![Object Storage](https://img.shields.io/badge/Storage-MinIO%20S3%20%2B%20ZIP%20Archive-c72c48.svg?logo=minio)](https://min.io/)
[![OpenSearch](https://img.shields.io/badge/Search-OpenSearch%20%2F%20ES%20REST-005EB8.svg?logo=opensearch)](https://opensearch.org/)
[![RADIUS](https://img.shields.io/badge/RADIUS-RFC%202865%20%7C%202866-green.svg)](https://freeradius.org/)

Hệ thống dịch vụ Backend xây dựng theo kiến trúc **Modular Monolith (Domain-Driven Design)**, cung cấp nền tảng quản trị điều hành tập trung và Cổng chào Captive Portal cho **1.584 điểm phát sóng Wi-Fi tại Nhà văn hóa thôn, tổ dân phố trên toàn bộ 114 Phường / Xã / Đặc khu thuộc Thành phố Hải Phòng** (chuẩn địa bàn 2 cấp theo Nghị quyết 1669/NQ-UBTVQH15).

---

## 📑 Mục Lục
1. [Tổng Quan Kiến Trúc & Thiết Kế Lõi](#-tổng-quan-kiến-trúc--thiết-kế-lõi)
2. [Sơ Đồ Tích Hợp Toàn Diện](#-sơ-đồ-tích-hợp-toàn-diện)
3. [Kiến Trúc Lưu Trữ Log 3 Tầng (Nóng — Ấm — Lạnh)](#-kiến-trúc-lưu-trữ-log-3-tầng-nóng--ấm--lạnh)
4. [Vòng Đời Phiên & Bảo Lưu Pháp Lý 12 Tháng](#-vòng-đời-phiên--bảo-lưu-pháp-lý-12-tháng)
5. [Cấu Trúc Các Module Nghiệp Vụ](#-cấu-trúc-các-module-nghiệp-vụ)
6. [Tích Hợp Thiết Bị Phần Cứng & Hạ Tầng Mạng](#-tích-hợp-thiết-bị-phần-cứng--hạ-tầng-mạng)
7. [Danh Mục REST API Chuẩn Hóa](#-danh-mục-rest-api-chuẩn-hóa)
8. [Cơ Sở Dữ Liệu & 45 Bản Migration Flyway (V1 – V45)](#-cơ-sở-dữ-liệu--45-bản-migration-flyway-v1--v45)
9. [Hướng Dẫn Cấu Hình Biến Môi Trường & Khởi Chạy](#-hướng-dẫn-cấu-hình-biến-môi-trường--khởi-chạy)
10. [Kiểm Thử Tự Động](#-kiểm-thử-tự-động)

---

## 🏛 Tổng Quan Kiến Trúc & Thiết Kế Lõi

- **Modular Monolith (DDD):** Các module nghiệp vụ (`portal`, `sessions`, `locations`, `devices`, `gateway`, `network`, `archive`, `campaigns`, `surveys`, `incidents`, `geography`, `reporting`, `verification`, `audit`, `authentication`, `upload`, `settings`) được phân tách ranh giới rõ ràng qua Service/DTO.
- **Phân cấp chính quyền 3 vai trò & Cô lập địa bàn:**
  - `ROLE_SUPER_ADMIN`: Toàn quyền quản trị, cấu hình hệ thống, RBAC, chạy nén dữ liệu & điều khiển thiết bị.
  - `ROLE_SOTTTT_ADMIN` *(Cán bộ Sở KH&CN TP. Hải Phòng)*: Quản lý toàn thành phố (114 địa bàn), phê duyệt chiến dịch, nghiệm thu sự cố, xuất báo cáo Sở KH&CN (PDF con dấu đỏ / CSV).
  - `ROLE_COMMUNE_OFFICER` *(Cán bộ UBND Phường / Xã / Đặc khu)*: Cô lập phạm vi dữ liệu qua `AdminScopeService` theo đúng đơn vị cấp 2 được gán.
- **Bảo mật & Chống brute-force:** Stateless JWT Bearer, mật khẩu băm BCrypt, khóa tạm sau 5 lần đăng nhập sai (`account_lockout_duration_min`), bắt buộc đổi mật khẩu lần đầu (`must_change_password`), kiểm toán bất biến qua hàng đợi non-blocking `AuditService`.

---

## 🔄 Sơ Đồ Tích Hợp Toàn Diện

```mermaid
graph TB
    subgraph CLIENT_LAYER ["NGƯỜI DÂN & CÁN BỘ 3 CẤP"]
        CITIZEN["Thiết bị Di động Công dân<br/>(iOS CNA / Android Captive Portal)"]
        ADMIN["Cán bộ Quản trị / Sở KH&CN / UBND Cơ sở"]
    end

    subgraph EDGE_LAYER ["HẠ TẦNG THỰC ĐỊA (1.584 NVH)"]
        ROUTER["Router Biên Grandstream GWN7002<br/>(192.168.80.1:8080/gwn_login)"]
        AP_MESH["Viettel Mesh AP (Bridge, LAN GWN)"]
    end

    subgraph BACKEND_CORE ["WIFI-CAPTIVE BACKEND (Spring Boot 3.3.4)"]
        PORTAL_SVC["Portal Engine & Media Stream (HTTP 206)"]
        SESSION_MGR["Session State Machine & 2-Way Cloud Sync"]
        RADIUS_SRV["Embedded RADIUS Server (UDP 1812/1813)"]
        OTP_SVC["OTP Service & 30-Day MAC Remember"]
        LEGAL_SVC["AccessLogRetentionService (+365 ngày)"]
        ARCHIVE_SVC["LogArchiveService (ZIP cuối tháng + Stats Rollup)"]
        OS_SVC["OpenSearchLogService (Async _bulk & _search)"]
        MINIO_SVC["StorageServiceImpl (MinIO / Local)"]
    end

    subgraph INFRA_SERVICES ["HẠ TẦNG LƯU TRỮ & CLOUD"]
        POSTGRES[("PostgreSQL 16<br/>(Hot Data 15–30 ngày + Daily Stats)")]
        OPENSEARCH[("OpenSearch 2.17<br/>(Index tháng wifi-access-logs-YYYY.MM)")]
        MINIO_S3[("MinIO S3 Storage<br/>(Media + Gói ZIP Archive 12 tháng)")]
        UPSTASH_REDIS[("Upstash Redis TLS<br/>(OTP TTL, Distributed Lock, Cache)")]
        GWN_CLOUD["Grandstream GDMS / GWN Open API"]
    end

    CITIZEN -->|Wi-Fi| AP_MESH --> ROUTER
    ROUTER -->|HTTP /portal| PORTAL_SVC
    ROUTER -.->|RADIUS UDP| RADIUS_SRV
    ADMIN -->|HTTPS JWT| BACKEND_CORE

    SESSION_MGR <-->|Sync 2 chiều| GWN_CLOUD
    SESSION_MGR -->|Kết thúc phiên| LEGAL_SVC
    LEGAL_SVC --> POSTGRES
    LEGAL_SVC -.->|Async queue| OS_SVC --> OPENSEARCH

    ARCHIVE_SVC -->|Đọc lô + Tổng hợp ngày| POSTGRES
    ARCHIVE_SVC -->|Đẩy bù index| OPENSEARCH
    ARCHIVE_SVC -->|Nén ZIP + Verify| MINIO_S3
    BACKEND_CORE --> UPSTASH_REDIS
```

---

## 🧊 Kiến Trúc Lưu Trữ Log 3 Tầng (Nóng — Ấm — Lạnh)

Nhằm giữ PostgreSQL luôn gọn nhẹ khi vận hành 1.584 Nhà văn hóa mà vẫn đảm bảo tra cứu tức thì và tuân thủ bảo lưu pháp lý 12 tháng (Nghị định 147/2024/NĐ-CP):

1. **Tầng Nóng — PostgreSQL (`15–30` ngày gần nhất):**
   - Lưu giao dịch tức thời phục vụ vận hành hàng ngày.
2. **Tầng Ấm — OpenSearch (`wifi-access-logs-yyyy.MM`, mặc định `365` ngày):**
   - [`OpenSearchLogService.java`](file:///C:/projects/wifi/backend/src/main/java/com/wificaptive/network/service/OpenSearchLogService.java) giao tiếp qua HTTP/HTTPS REST `_bulk` & `_search` (tương thích cả **OpenSearch 2.x** lẫn **Elasticsearch 8.x**).
   - Nhận dữ liệu real-time bất đồng bộ qua `BlockingQueue` (xả lô mỗi 2 giây) và tự động đẩy bù khi nén cuối tháng.
   - API tra cứu `/api/v1/admin/access-logs?source=AUTO|DB|OPENSEARCH` tự động truy vấn OpenSearch (cả các tháng đã dọn khỏi DB sang MinIO) và tự động fallback về PostgreSQL nếu OpenSearch chưa bật/gián đoạn.
3. **Tầng Lạnh — MinIO S3 Gói Nén `.zip` (`log_archive_batches`):**
   - [`LogArchiveScheduler.java`](file:///C:/projects/wifi/backend/src/main/java/com/wificaptive/archive/scheduler/LogArchiveScheduler.java) chạy định kỳ lúc **`02:00` sáng ngày cuối tháng** (cron `0 0 2 L * *`, khóa phân tán Redis `DistributedLockService`):
     - **`access_logs_retention`** (nóng `30d` → ZIP MinIO `365d`).
     - **`gateway_transactions`** (nóng `15d` → ZIP MinIO `180d`, chạy trước `guest_sessions`).
     - **`guest_sessions`** (chỉ các phiên đã đóng `EXPIRED/REVOKED/FAILED/PENDING` > `30d`, giữ nguyên phiên `AUTHORIZED` đang chạy): cộng dồn vào bảng **`daily_location_session_stats`** (`stat_date`, `location_id`, `status`, `session_count`, `total_bytes`), gỡ tham chiếu FK ở `gateway_transactions.session_id`, rồi nén `.zip` lên MinIO (`365d`) trước khi xóa DB. [`AnalyticsService`](file:///C:/projects/wifi/backend/src/main/java/com/wificaptive/analytics/service/AnalyticsService.java) và [`GovernmentReportService`](file:///C:/projects/wifi/backend/src/main/java/com/wificaptive/reporting/service/GovernmentReportService.java) tự động gộp dữ liệu nóng + `daily_location_session_stats` nên báo cáo Tuần/Tháng/Quý/Năm không bị hụt số liệu.
     - **`audit_events`** (nóng `30d` → ZIP MinIO `365d`).
     - **Dọn rác nhẹ:** Xóa `remembered_devices` hết hạn OTP quá `7d` và cắt tỉa `portal_template_versions` vượt quá `20` phiên bản/mẫu.
   - **An toàn dữ liệu:** Chỉ chạy `DELETE` theo lô (tối đa `1.000` ID/lệnh) **sau khi** đã upload `.zip` kèm checksum SHA-256 và xác minh `statObject` thành công trên MinIO.
   - **Dọn gói hết hạn (`03:30` sáng hằng ngày):** Xóa file `.zip` trên MinIO quá `retained_until` (đánh dấu `EXPIRED_PURGED`) và xóa index tháng trên OpenSearch quá `OPENSEARCH_RETENTION_DAYS`.
   - **Cấu hình số ngày linh hoạt:** Đọc mặc định từ biến môi trường (`LOG_ARCHIVE_*`), cho phép ghi đè trực tuyến qua bảng `system_settings` (không cần restart server), hoặc khôi phục về mặc định `ENV` và bấm chạy thử trực tiếp qua API/UI.

---

## ⏳ Vòng Đời Phiên & Bảo Lưu Pháp Lý 12 Tháng

- Khi phiên Wi-Fi kết thúc (`EXPIRED`, `REVOKED`), [`AccessLogRetentionService.java`](file:///C:/projects/wifi/backend/src/main/java/com/wificaptive/network/service/AccessLogRetentionService.java) ghi snapshot bất biến vào `access_logs_retention` với `retained_until = authenticated_at + 365 ngày` và xếp vào hàng đợi OpenSearch.
- Các bản ghi quá `365 ngày` chưa kịp archive cũng được job `03:00` AM dọn tự động; dữ liệu đã nén sang MinIO tiếp tục được bảo lưu đủ 365 ngày để tải xuống kiểm tra bất kỳ lúc nào.

---

## 📦 Cấu Trúc Các Module Nghiệp Vụ

Toàn bộ mã nguồn nằm tại package `com.wificaptive`:

| Module Package | Nhiệm Vụ Nghiệp Vụ Cốt Lõi |
|---|---|
| **`archive`** | Nén lịch sử cuối tháng thành `.zip` đẩy MinIO, quản lý `log_archive_batches`, tổng hợp `daily_location_session_stats`, cấu hình động ENV/DB và API tải/chạy thử. |
| **`network`** | Nhật ký 12 tháng (`access_logs_retention`), tích hợp `OpenSearchLogService` (async `_bulk`, `_search`, đồng bộ & dọn index tháng), `mac_blacklist`, `dns_domain_rules`. |
| **`portal`** | Xử lý bẫy CNA HTTP `/portal`, phát truyền thông đa phương tiện, kiểm tra điều khoản, tạo link xem trước ký số. |
| **`sessions`** | Máy trạng thái phiên công dân, đồng bộ 2 chiều phiên GWN Cloud (`SessionCleanupScheduler`), tính lưu lượng và đóng phiên hết hạn/nhàn rỗi. |
| **`locations`** | Danh bạ 1.584 Nhà văn hóa gắn 114 Phường/Xã/Đặc khu, nhóm điểm, cấu hình thời lượng phiên, Import/Export Excel 2 bước. |
| **`devices`** | Quản lý Router GWN7002, Viettel Mesh AP theo cổng LAN GWN, đồng bộ GDMS Cloud, Agent Mesh tự đăng ký, đổi thiết bị. |
| **`gateway`** | Adapter điều khiển biên (`GwnCloudGatewayAdapter`, `MockGatewayAdapter`), mở/ngắt tường lửa, nhật ký `gateway_transactions`. |
| **`campaigns` / `surveys`** | Chiến dịch đa phương tiện (Banner/Gallery/Video) có quy trình trình/duyệt/từ chối và khảo sát rẽ nhánh. |
| **`incidents`** | Tự động mở sự cố khi Router/cổng AP OFFLINE, tiếp nhận phản ánh công dân, theo dõi cam kết SLA & nghiệm thu. |
| **`geography`** | Cây địa bàn hành chính 2 cấp TP. Hải Phòng (114 Phường/Xã/Đặc khu — V43) và `AdminScopeService` cô lập phạm vi dữ liệu. |
| **`reporting`** | Tổng hợp báo cáo Sở KH&CN (gộp `guest_sessions` + `daily_location_session_stats`), xuất PDF con dấu đỏ (OpenPDF) và CSV. |
| **`upload`** | Lưu trữ MinIO S3 / Local fallback (`StorageServiceImpl`), stream media HTTP 206 Byte-Range và stream `.zip` archive an toàn bộ nhớ. |
| **`verification` / `audit` / `authentication` / `settings`** | OTP SMS & nhớ MAC 30 ngày (`Upstash Redis`), Audit Log non-blocking, Tài khoản 3 cấp & Ma trận RBAC, Tham số hệ thống `system_settings`. |

---

## 🔌 Tích Hợp Thiết Bị Phần Cứng & Hạ Tầng Mạng

- **Grandstream GWN7002 & GDMS Cloud:** Chuyển hướng HTTP `/portal` (tránh lỗi SSL CNA trên Android/iOS), mở tường lửa nội bộ `192.168.80.1:8080/gwn_login`, đồng bộ thiết bị và lưu lượng `rxBytes + txBytes` từ GDMS Open API v1.0.0.
- **Viettel Mesh AP (Bridge Mode):** Thu thập trạng thái qua cổng LAN router GWN (`MESH_GWN_PORT_MAP`) hoặc Mesh Agent (`/api/v1/agent/mesh/*`).
- **Embedded RADIUS Server:** Cổng UDP `1812` (Auth) và `1813` (Acct) nội bộ (NAT từ cổng ngoài `51812/51813`).
- **Upstash Redis:** Lưu OTP TTL 300s, giới hạn tần suất gửi OTP (60s/lần), khóa phân tán `DistributedLockService` cho mọi scheduler trên Kubernetes.

---

## 📡 Danh Mục REST API Chính

### 1. Cổng chào Công dân (Public)
| Phương thức | Đường dẫn API | Mô tả |
|---|---|---|
| `GET` | `/api/portal/init?location={slug}` | Khởi tạo Cổng chào, chiến dịch, khảo sát tại Nhà văn hóa. |
| `POST` | `/api/portal/login` | Xác thực 1 chạm / OTP và cấp quyền truy cập mạng. |
| `GET` / `POST` | `/api/portal/session/{token}` / `/disconnect` | Theo dõi trạng thái phiên còn hạn và tự ngắt kết nối. |
| `GET` | `/api/portal/media/**`, `/uploads/**` | Stream hình ảnh và video MP4 hỗ trợ HTTP 206 Byte-Range. |
| `POST` | `/api/verification/otp/send`, `/verify` | Gửi và xác thực OTP 6 số, nhớ thiết bị 30 ngày. |
| `POST` | `/api/incidents/citizen-report` | Công dân gửi phản ánh sự cố Wi-Fi tại điểm phát. |

### 2. Quản trị & Lưu trữ Archive / OpenSearch (Bearer JWT + RBAC)
| Phương thức | Đường dẫn API | Mô tả |
|---|---|---|
| `GET` | `/api/v1/admin/access-logs?source=AUTO\|DB\|OPENSEARCH` | Tra cứu Nhật ký 12 tháng trên PostgreSQL hoặc OpenSearch. |
| `GET` | `/api/v1/admin/access-logs/opensearch/status` | Kiểm tra trạng thái kết nối cụm OpenSearch và số document đã index. |
| `POST` | `/api/v1/admin/access-logs/opensearch/sync` | Đồng bộ toàn bộ nhật ký nóng từ PostgreSQL lên OpenSearch *(SETTINGS:EDIT)*. |
| `GET` | `/api/v1/admin/archives` | Danh sách gói nén `.zip` đã đẩy lên MinIO kèm checksum và hạn bảo lưu. |
| `GET` | `/api/v1/admin/archives/{id}/download` | Stream tải xuống tệp `.zip` từ MinIO về máy quản trị. |
| `GET` / `PUT` / `DELETE` | `/api/v1/admin/archives/config` (`/overrides`) | Xem/chỉnh số ngày giữ nóng & bảo lưu MinIO (`ENV` + `system_settings`). |
| `POST` | `/api/v1/admin/archives/run` | Chạy thủ công chu kỳ nén ZIP + dọn DB ngay *(hỗ trợ `hotDaysOverride` để test)*. |
| `GET` | `/api/v1/admin/reports/government/*` | Báo cáo Sở KH&CN theo 114 địa bàn, xuất PDF con dấu đỏ / CSV. |
| `GET` | `/api/admin/analytics/overview`, `/funnel` | Thống kê tổng quan & phễu xác thực (gộp DB nóng + `daily_location_session_stats`). |

---

## 🗄 Cơ Sở Dữ Liệu & 45 Bản Migration Flyway (V1 – V45)

| Nhóm Migration | Nội Dung Nghiệp Vụ Chính |
|---|---|
| **V1 – V10** | Bảng lõi (`wifi_locations`, `guest_sessions`, `gateway_transactions`, `audit_events`), cây địa bàn, chiến dịch, khảo sát, sự cố GIS, `access_logs_retention`, RBAC, `system_settings`, dữ liệu Hải Phòng. |
| **V11 – V23** | Xóa mềm NVH, thống nhất nhà mạng Viettel, giới hạn người dùng đồng thời, phản ánh công dân, phiên bản giao diện cổng chào (`V21`), nhóm điểm (`V22`), sổ lịch sử báo cáo (`V23`). |
| **V24 – V32** | Xóa chiến dịch an toàn (`V24`), gallery đa phương tiện (`V25`), đổi mật khẩu bắt buộc (`V26`), chỉ mục hiệu năng (`V27`), đồng bộ thiết bị thực & dọn dữ liệu giả (`V28–V32`). |
| **V33 – V43** | Chuẩn hóa cơ quan chủ quản **Sở KH&CN** (`V34`), cổng LAN GWN (`V37`, `V40`, `V41`), xóa thiết bị demo ảo (`V39`), chuẩn hóa RBAC 3 cấp (`V42`) và **cây địa bàn 2 cấp 114 Phường / Xã / Đặc khu theo NQ 1669** (`V43`). |
| **V44** | Tạo bảng `log_archive_batches` (quản lý gói `.zip` MinIO) và `daily_location_session_stats` (tổng hợp phiên theo ngày phục vụ dọn DB hàng tháng không mất số liệu báo cáo). |
| **V45** | Xóa cấu hình giới hạn client và băng thông giả định khỏi `wifi_locations`, cùng bảng chính sách băng thông không còn sử dụng. |

---

## 🚀 Hướng Dẫn Cấu Hình Biến Môi Trường & Khởi Chạy

### Yêu Cầu Môi Trường
- **Java:** JDK 17 LTS (Eclipse Temurin / OpenJDK 17)
- **Apache Maven:** `>= 3.9`
- **Hạ tầng:** PostgreSQL 16, Redis (Upstash TLS hoặc Redis 7), MinIO S3, OpenSearch 2.x (tùy chọn)

### Cấu Hình Mẫu (`backend/.env` hoặc Kubernetes Environment)
> **Lưu ý an toàn:** Không bao giờ commit mật khẩu, token hay khóa bí mật thật vào mã nguồn Git.

```properties
# Máy chủ
SERVER_PORT=8080
SPRING_PROFILES_ACTIVE=prod
TZ=Asia/Ho_Chi_Minh

# PostgreSQL
SPRING_DATASOURCE_URL=jdbc:postgresql://<postgres-host>:5432/wifi_haiphong
POSTGRES_USER=postgres
POSTGRES_PASSWORD=<your-postgres-password>

# Redis / Upstash
REDIS_HOST=<your-redis-host>
REDIS_PORT=6379
REDIS_SSL_ENABLED=true
REDIS_PASSWORD=<your-redis-password>
UPSTASH_REDIS_REST_URL=https://<your-redis-host>
UPSTASH_REDIS_REST_TOKEN=<your-upstash-token>

# MinIO Object Storage (Media & Kho nén ZIP Archive)
MINIO_ENABLED=true
MINIO_ENDPOINT=http://minio.minio.svc.cluster.local:9000
MINIO_ACCESS_KEY=<your-minio-access-key>
MINIO_SECRET_KEY=<your-minio-secret-key>
MINIO_BUCKET=wifi-haiphong
MINIO_PUBLIC_URL=https://<your-minio-public-domain>/wifi-haiphong

# Nén lịch sử cuối tháng -> ZIP MinIO -> Dọn DB
LOG_ARCHIVE_ENABLED=true
LOG_ARCHIVE_CRON=0 0 2 L * *
LOG_ARCHIVE_MINIO_PURGE_CRON=0 30 3 * * *
LOG_ARCHIVE_BATCH_SIZE=2000
LOG_ARCHIVE_ACCESS_LOG_HOT_DAYS=30
LOG_ARCHIVE_ACCESS_LOG_MINIO_DAYS=365
LOG_ARCHIVE_GATEWAY_TX_HOT_DAYS=15
LOG_ARCHIVE_GATEWAY_TX_MINIO_DAYS=180
LOG_ARCHIVE_AUDIT_EVENT_HOT_DAYS=30
LOG_ARCHIVE_AUDIT_EVENT_MINIO_DAYS=365
LOG_ARCHIVE_GUEST_SESSION_HOT_DAYS=30
LOG_ARCHIVE_GUEST_SESSION_MINIO_DAYS=365
LOG_ARCHIVE_REMEMBERED_DEVICE_GRACE_DAYS=7
LOG_ARCHIVE_PORTAL_TEMPLATE_MAX_VERSIONS=20

# OpenSearch Log Pipeline (Tra cứu nhanh 12 tháng)
OPENSEARCH_ENABLED=true
OPENSEARCH_URIS=http://manage-wifi-opensearch.manage-wifi.svc.cluster.local:9200
OPENSEARCH_USERNAME=
OPENSEARCH_PASSWORD=
OPENSEARCH_INSECURE_SSL=false
OPENSEARCH_INDEX_PREFIX=wifi-access-logs
OPENSEARCH_RETENTION_DAYS=365

# Grandstream GWN Cloud & RADIUS
GATEWAY_ADAPTER_TYPE=gwn_cloud
GWN_CLOUD_BASE_URL=https://oc.gwn.cloud
GWN_CLOUD_APP_ID=<your-gwn-app-id>
GWN_CLOUD_APP_SECRET=<your-gwn-app-secret>
GWN_CLOUD_NETWORK_ID=<your-network-id>
GWN_CLOUD_DEVICE_MAC=<your-gateway-mac>
RADIUS_ENABLED=true
RADIUS_PORT=1812
RADIUS_ACCT_PORT=1813
RADIUS_SHARED_SECRET=<your-radius-secret>

# JWT & Admin khởi tạo
JWT_SECRET=<your-base64-jwt-secret>
JWT_EXPIRATION_HOURS=24
ADMIN_BOOTSTRAP_USERNAME=admin
ADMIN_BOOTSTRAP_PASSWORD=<change-me-on-first-login>
```

### Lệnh Chạy Phát Triển
```powershell
mvn clean compile
mvn spring-boot:run
```
Kiểm tra sức khỏe ứng dụng tại `http://localhost:8081/actuator/health` (hoặc cổng cấu hình trong `SERVER_PORT`).
Mọi response Backend có header `X-Wifi-Deployment-Site` (`DC`, `DR`, `LOCAL` hoặc `UNKNOWN`). Có thể đặt `WIFI_DEPLOYMENT_SITE` để ghi đè nhãn; profile `prod` mặc định là `DC`.

---

## 🧪 Kiểm Thử Tự Động

Chạy nhóm Unit Tests cho phân hệ nén archive, lưu trữ MinIO, OpenSearch, báo cáo và kiểm toán:
```powershell
mvn test -Dtest="OpenSearchLogServiceTest,LogArchiveServiceTest,StorageServiceArchiveTest,AnalyticsServiceTest,GovernmentReportServiceTest,AccessLogRetentionServiceTest,AuditServiceTest"
```
- **Lưu ý môi trường test H2:** Migration cũ `V32__fix_legacy_admin_user_roles_and_cleanup.sql` dùng cú pháp PostgreSQL `DELETE ... USING` nên các `@SpringBootTest` khởi tạo toàn bộ Flyway trên H2 sẽ cần chạy trên PostgreSQL hoặc tách cấu hình test Flyway; toàn bộ 16 unit tests Mockito & `HttpServer` cục bộ cho Archive / MinIO / OpenSearch / Báo cáo chạy độc lập và pass `16/16`.
