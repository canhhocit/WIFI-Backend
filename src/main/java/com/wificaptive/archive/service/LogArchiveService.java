package com.wificaptive.archive.service;
import java.util.UUID;

import com.wificaptive.archive.config.LogArchiveProperties;
import com.wificaptive.archive.dto.ArchiveConfigDto;
import com.wificaptive.archive.dto.ArchiveRunResultDto;
import com.wificaptive.archive.dto.LogArchiveBatchDto;
import com.wificaptive.archive.dto.UpdateArchiveConfigRequest;
import com.wificaptive.archive.entity.ArchiveType;
import com.wificaptive.archive.entity.DailyLocationSessionStats;
import com.wificaptive.archive.entity.LogArchiveBatch;
import com.wificaptive.archive.repository.DailyLocationSessionStatsRepository;
import com.wificaptive.archive.repository.LogArchiveBatchRepository;
import com.wificaptive.audit.entity.AuditAction;
import com.wificaptive.audit.entity.AuditEvent;
import com.wificaptive.audit.repository.AuditEventRepository;
import com.wificaptive.audit.service.AuditService;
import com.wificaptive.common.exception.BadRequestException;
import com.wificaptive.common.exception.ResourceNotFoundException;
import com.wificaptive.gateway.entity.GatewayTransaction;
import com.wificaptive.gateway.repository.GatewayTransactionRepository;
import com.wificaptive.network.entity.AccessLogRetention;
import com.wificaptive.network.repository.AccessLogRetentionRepository;
import com.wificaptive.network.service.OpenSearchLogService;
import com.wificaptive.portal.template.entity.PortalTemplateVersion;
import com.wificaptive.portal.template.repository.PortalTemplateVersionRepository;
import com.wificaptive.sessions.entity.SessionStatus;
import com.wificaptive.sessions.repository.GuestSessionRepository;
import com.wificaptive.settings.entity.SystemSetting;
import com.wificaptive.settings.repository.SystemSettingRepository;
import com.wificaptive.upload.dto.ArchiveObjectRef;
import com.wificaptive.upload.service.StorageService;
import com.wificaptive.verification.repository.RememberedDeviceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import com.wificaptive.network.dto.AccessLogRetentionDto;

@Service
public class LogArchiveService {

    private static final Logger log = LoggerFactory.getLogger(LogArchiveService.class);
    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final DateTimeFormatter TS_FILE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    public static final String KEY_ENABLED = "archive.enabled";
    public static final String KEY_ACCESS_LOG_HOT_DAYS = "archive.access_log.hot_days";
    public static final String KEY_ACCESS_LOG_MINIO_DAYS = "archive.access_log.minio_days";
    public static final String KEY_GATEWAY_TX_HOT_DAYS = "archive.gateway_tx.hot_days";
    public static final String KEY_GATEWAY_TX_MINIO_DAYS = "archive.gateway_tx.minio_days";
    public static final String KEY_AUDIT_EVENT_HOT_DAYS = "archive.audit_event.hot_days";
    public static final String KEY_AUDIT_EVENT_MINIO_DAYS = "archive.audit_event.minio_days";
    public static final String KEY_GUEST_SESSION_HOT_DAYS = "archive.guest_session.hot_days";
    public static final String KEY_GUEST_SESSION_MINIO_DAYS = "archive.guest_session.minio_days";
    public static final String KEY_REMEMBERED_GRACE_DAYS = "archive.remembered_device.grace_days";
    public static final String KEY_TEMPLATE_MAX_VERSIONS = "archive.portal_template.max_versions";

    private final LogArchiveProperties properties;
    private final StorageService storageService;
    private final LogArchiveBatchRepository batchRepository;
    private final DailyLocationSessionStatsRepository dailyStatsRepository;
    private final AccessLogRetentionRepository accessLogRepository;
    private final GatewayTransactionRepository gatewayTxRepository;
    private final AuditEventRepository auditEventRepository;
    private final GuestSessionRepository guestSessionRepository;
    private final RememberedDeviceRepository rememberedDeviceRepository;
    private final PortalTemplateVersionRepository templateVersionRepository;
    private final SystemSettingRepository settingRepository;
    private final AuditService auditService;
    private final TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    private OpenSearchLogService openSearchLogService;

    public void setOpenSearchLogService(OpenSearchLogService openSearchLogService) {
        this.openSearchLogService = openSearchLogService;
    }

    public LogArchiveService(
            LogArchiveProperties properties,
            StorageService storageService,
            LogArchiveBatchRepository batchRepository,
            DailyLocationSessionStatsRepository dailyStatsRepository,
            AccessLogRetentionRepository accessLogRepository,
            GatewayTransactionRepository gatewayTxRepository,
            AuditEventRepository auditEventRepository,
            GuestSessionRepository guestSessionRepository,
            RememberedDeviceRepository rememberedDeviceRepository,
            PortalTemplateVersionRepository templateVersionRepository,
            SystemSettingRepository settingRepository,
            AuditService auditService,
            PlatformTransactionManager transactionManager
    ) {
        this.properties = properties;
        this.storageService = storageService;
        this.batchRepository = batchRepository;
        this.dailyStatsRepository = dailyStatsRepository;
        this.accessLogRepository = accessLogRepository;
        this.gatewayTxRepository = gatewayTxRepository;
        this.auditEventRepository = auditEventRepository;
        this.guestSessionRepository = guestSessionRepository;
        this.rememberedDeviceRepository = rememberedDeviceRepository;
        this.templateVersionRepository = templateVersionRepository;
        this.settingRepository = settingRepository;
        this.auditService = auditService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public ZoneId getZone() {
        try {
            return ZoneId.of(properties.getZone());
        } catch (Exception e) {
            return ZoneId.of("Asia/Ho_Chi_Minh");
        }
    }

    public boolean isArchiveEnabled() {
        return getBooleanSetting(KEY_ENABLED, properties.isEnabled());
    }

    public ArchiveConfigDto getEffectiveConfig() {
        Map<String, String> sources = new LinkedHashMap<>();
        boolean enabled = resolveBoolean(KEY_ENABLED, properties.isEnabled(), "enabled", sources);
        int accessHot = resolveInt(KEY_ACCESS_LOG_HOT_DAYS, properties.getAccessLogHotDays(), "accessLogHotDays", sources);
        int accessMinio = resolveInt(KEY_ACCESS_LOG_MINIO_DAYS, properties.getAccessLogMinioDays(), "accessLogMinioDays", sources);
        int gwHot = resolveInt(KEY_GATEWAY_TX_HOT_DAYS, properties.getGatewayTxHotDays(), "gatewayTxHotDays", sources);
        int gwMinio = resolveInt(KEY_GATEWAY_TX_MINIO_DAYS, properties.getGatewayTxMinioDays(), "gatewayTxMinioDays", sources);
        int auditHot = resolveInt(KEY_AUDIT_EVENT_HOT_DAYS, properties.getAuditEventHotDays(), "auditEventHotDays", sources);
        int auditMinio = resolveInt(KEY_AUDIT_EVENT_MINIO_DAYS, properties.getAuditEventMinioDays(), "auditEventMinioDays", sources);
        int sessHot = resolveInt(KEY_GUEST_SESSION_HOT_DAYS, properties.getGuestSessionHotDays(), "guestSessionHotDays", sources);
        int sessMinio = resolveInt(KEY_GUEST_SESSION_MINIO_DAYS, properties.getGuestSessionMinioDays(), "guestSessionMinioDays", sources);
        int remGrace = resolveInt(KEY_REMEMBERED_GRACE_DAYS, properties.getRememberedDeviceGraceDays(), "rememberedDeviceGraceDays", sources);
        int tplMax = resolveInt(KEY_TEMPLATE_MAX_VERSIONS, properties.getPortalTemplateMaxVersions(), "portalTemplateMaxVersions", sources);

        Map<String, Long> tableCounts = new LinkedHashMap<>();
        tableCounts.put("accessLogs", accessLogRepository.count());
        tableCounts.put("gatewayTransactions", gatewayTxRepository.count());
        tableCounts.put("auditEvents", auditEventRepository.count());
        tableCounts.put("guestSessions", guestSessionRepository.count());
        tableCounts.put("rememberedDevices", rememberedDeviceRepository.count());
        tableCounts.put("dailySessionStats", dailyStatsRepository.count());

        return new ArchiveConfigDto(
                enabled,
                properties.getCron(),
                properties.getPurgeExpiredCron(),
                properties.getBatchSize(),
                storageService.isMinioActive(),
                accessHot,
                accessMinio,
                gwHot,
                gwMinio,
                auditHot,
                auditMinio,
                sessHot,
                sessMinio,
                remGrace,
                tplMax,
                sources,
                tableCounts
        );
    }

    @Transactional
    public ArchiveConfigDto updateConfig(UpdateArchiveConfigRequest req, String actorUsername) {
        if (req.getEnabled() != null) {
            upsertSetting(KEY_ENABLED, String.valueOf(req.getEnabled()), "Bật/tắt tiến trình tự động nén lịch sử lên MinIO");
        }
        if (req.getAccessLogHotDays() != null) {
            upsertSetting(KEY_ACCESS_LOG_HOT_DAYS, String.valueOf(req.getAccessLogHotDays()), "Số ngày giữ nóng Nhật ký truy cập pháp lý trong DB");
        }
        if (req.getAccessLogMinioDays() != null) {
            upsertSetting(KEY_ACCESS_LOG_MINIO_DAYS, String.valueOf(req.getAccessLogMinioDays()), "Số ngày bảo lưu file ZIP Nhật ký truy cập trên MinIO");
        }
        if (req.getGatewayTxHotDays() != null) {
            upsertSetting(KEY_GATEWAY_TX_HOT_DAYS, String.valueOf(req.getGatewayTxHotDays()), "Số ngày giữ nóng Giao dịch Gateway trong DB");
        }
        if (req.getGatewayTxMinioDays() != null) {
            upsertSetting(KEY_GATEWAY_TX_MINIO_DAYS, String.valueOf(req.getGatewayTxMinioDays()), "Số ngày bảo lưu file ZIP Giao dịch Gateway trên MinIO");
        }
        if (req.getAuditEventHotDays() != null) {
            upsertSetting(KEY_AUDIT_EVENT_HOT_DAYS, String.valueOf(req.getAuditEventHotDays()), "Số ngày giữ nóng Nhật ký kiểm toán trong DB");
        }
        if (req.getAuditEventMinioDays() != null) {
            upsertSetting(KEY_AUDIT_EVENT_MINIO_DAYS, String.valueOf(req.getAuditEventMinioDays()), "Số ngày bảo lưu file ZIP Nhật ký kiểm toán trên MinIO");
        }
        if (req.getGuestSessionHotDays() != null) {
            upsertSetting(KEY_GUEST_SESSION_HOT_DAYS, String.valueOf(req.getGuestSessionHotDays()), "Số ngày giữ nóng Phiên truy cập trong DB trước khi chốt thống kê & nén");
        }
        if (req.getGuestSessionMinioDays() != null) {
            upsertSetting(KEY_GUEST_SESSION_MINIO_DAYS, String.valueOf(req.getGuestSessionMinioDays()), "Số ngày bảo lưu file ZIP Phiên truy cập trên MinIO");
        }
        if (req.getRememberedDeviceGraceDays() != null) {
            upsertSetting(KEY_REMEMBERED_GRACE_DAYS, String.valueOf(req.getRememberedDeviceGraceDays()), "Số ngày ân hạn trước khi xóa thiết bị nhớ OTP hết hạn");
        }
        if (req.getPortalTemplateMaxVersions() != null) {
            upsertSetting(KEY_TEMPLATE_MAX_VERSIONS, String.valueOf(req.getPortalTemplateMaxVersions()), "Số phiên bản giao diện Cổng chào giữ lại tối đa cho mỗi mẫu");
        }

        auditService.recordEvent(
                AuditAction.SYSTEM_SETTING_UPDATE,
                actorUsername != null ? actorUsername : "SYSTEM",
                "SYSTEM",
                "ARCHIVE_CONFIG",
                "ALL",
                "Cập nhật cấu hình nén & dọn dẹp dữ liệu định kỳ lên MinIO"
        );
        return getEffectiveConfig();
    }

    @Transactional
    public ArchiveConfigDto resetConfigOverrides(String actorUsername) {
        List<String> keys = List.of(
                KEY_ENABLED,
                KEY_ACCESS_LOG_HOT_DAYS,
                KEY_ACCESS_LOG_MINIO_DAYS,
                KEY_GATEWAY_TX_HOT_DAYS,
                KEY_GATEWAY_TX_MINIO_DAYS,
                KEY_AUDIT_EVENT_HOT_DAYS,
                KEY_AUDIT_EVENT_MINIO_DAYS,
                KEY_GUEST_SESSION_HOT_DAYS,
                KEY_GUEST_SESSION_MINIO_DAYS,
                KEY_REMEMBERED_GRACE_DAYS,
                KEY_TEMPLATE_MAX_VERSIONS
        );
        for (String key : keys) {
            settingRepository.findBySettingKey(key).ifPresent(settingRepository::delete);
        }
        auditService.recordEvent(
                AuditAction.SYSTEM_SETTING_UPDATE,
                actorUsername != null ? actorUsername : "SYSTEM",
                "SYSTEM",
                "ARCHIVE_CONFIG",
                "RESET_ENV",
                "Khôi phục cấu hình nén lịch sử về giá trị mặc định từ biến môi trường (ENV)"
        );
        return getEffectiveConfig();
    }

    @Transactional(readOnly = true)
    public Page<LogArchiveBatchDto> searchBatches(String archiveType, String status, Pageable pageable) {
        String cleanType = (archiveType != null && !archiveType.isBlank() && !"ALL".equalsIgnoreCase(archiveType))
                ? archiveType.trim().toUpperCase()
                : null;
        String cleanStatus = (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status))
                ? status.trim().toUpperCase()
                : null;
        return batchRepository.searchBatches(cleanType, cleanStatus, pageable).map(LogArchiveBatchDto::from);
    }

    public LogArchiveBatch getBatchForDownload(UUID id) {
        return batchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("LogArchiveBatch", "id", id));
    }

    public InputStream openBatchDownloadStream(LogArchiveBatch batch, String actorUsername) {
        if ("EXPIRED_PURGED".equalsIgnoreCase(batch.getStatus())) {
            throw new BadRequestException("Gói lưu trữ này đã hết hạn bảo lưu và bị xóa khỏi MinIO.");
        }
        InputStream stream = storageService.openArchiveStream(batch.getStorageType(), batch.getBucketName(), batch.getObjectKey());
        auditService.recordEvent(
                AuditAction.LOG_ARCHIVE_DOWNLOAD,
                actorUsername != null ? actorUsername : "SYSTEM",
                "SYSTEM",
                "LOG_ARCHIVE",
                String.valueOf(batch.getId()),
                "Tải về gói nén " + batch.getArchiveType() + " (" + batch.getObjectKey() + ")"
        );
        return stream;
    }

    /**
     * Chạy toàn bộ quy trình nén ZIP lên MinIO & dọn DB (theo lịch cuối tháng hoặc bấm chạy thử).
     */
    public ArchiveRunResultDto runArchiveCycle(
            String archiveTypeFilter,
            Integer hotDaysOverride,
            String triggeredBy,
            boolean forceRunEvenIfDisabled
    ) {
        ArchiveConfigDto cfg = getEffectiveConfig();
        if (!forceRunEvenIfDisabled && !cfg.enabled()) {
            return new ArchiveRunResultDto(
                    Instant.now(), triggeredBy, List.of(), 0, 0, 0,
                    "Tiến trình nén lưu trữ tự động đang tắt (archive.enabled = false)."
            );
        }

        Instant now = Instant.now();
        String actor = (triggeredBy != null && !triggeredBy.isBlank()) ? triggeredBy : "SCHEDULER";
        List<LogArchiveBatchDto> created = new ArrayList<>();
        Set<ArchiveType> targets = resolveTargets(archiveTypeFilter);

        // 1. Luôn dọn giao dịch Gateway TRƯỚC phiên truy cập để tránh khóa ngoại session_id
        if (targets.contains(ArchiveType.GATEWAY_TX)) {
            int hotDays = hotDaysOverride != null ? Math.max(0, hotDaysOverride) : cfg.gatewayTxHotDays();
            LogArchiveBatch b = archiveGatewayTransactions(now, hotDays, cfg.gatewayTxMinioDays(), cfg.batchSize(), actor);
            if (b != null) created.add(LogArchiveBatchDto.from(b));
        }

        // 2. Nhật ký truy cập pháp lý (12 tháng trên MinIO)
        if (targets.contains(ArchiveType.ACCESS_LOG)) {
            int hotDays = hotDaysOverride != null ? Math.max(0, hotDaysOverride) : cfg.accessLogHotDays();
            LogArchiveBatch b = archiveAccessLogs(now, hotDays, cfg.accessLogMinioDays(), cfg.batchSize(), actor);
            if (b != null) created.add(LogArchiveBatchDto.from(b));
        }

        // 3. Phiên truy cập công dân (Cách A: tổng hợp vào daily_location_session_stats trước khi nén & xóa)
        if (targets.contains(ArchiveType.GUEST_SESSION)) {
            int hotDays = hotDaysOverride != null ? Math.max(0, hotDaysOverride) : cfg.guestSessionHotDays();
            LogArchiveBatch b = archiveGuestSessions(now, hotDays, cfg.guestSessionMinioDays(), cfg.batchSize(), actor);
            if (b != null) created.add(LogArchiveBatchDto.from(b));
        }

        // 4. Nhật ký kiểm toán quản trị
        if (targets.contains(ArchiveType.AUDIT_EVENT)) {
            int hotDays = hotDaysOverride != null ? Math.max(0, hotDaysOverride) : cfg.auditEventHotDays();
            LogArchiveBatch b = archiveAuditEvents(now, hotDays, cfg.auditEventMinioDays(), cfg.batchSize(), actor);
            if (b != null) created.add(LogArchiveBatchDto.from(b));
        }

        // 5. Dọn rác nhẹ (thiết bị nhớ OTP hết hạn & phiên bản giao diện thừa) khi chạy ALL
        int deletedRemembered = 0;
        int deletedVersions = 0;
        if (archiveTypeFilter == null || archiveTypeFilter.isBlank() || "ALL".equalsIgnoreCase(archiveTypeFilter)) {
            int graceDays = hotDaysOverride != null ? Math.max(0, hotDaysOverride) : cfg.rememberedDeviceGraceDays();
            Instant remCutoff = now.minus(graceDays, ChronoUnit.DAYS);
            deletedRemembered = rememberedDeviceRepository.deleteByBypassOtpUntilBefore(remCutoff);
            deletedVersions = cleanupExcessTemplateVersions(cfg.portalTemplateMaxVersions());
        }

        int purgedExpired = purgeExpiredMinioArchives(now);
        if (openSearchLogService != null && openSearchLogService.isEnabled()) {
            openSearchLogService.purgeExpiredMonthlyIndices(now);
        }

        long totalArchivedRows = created.stream().mapToLong(b -> b.recordCount() != null ? b.recordCount() : 0L).sum();
        String msg = String.format(
                "Hoàn tất chu kỳ nén & dọn dữ liệu: tạo %d gói ZIP (%d bản ghi lên %s), xóa %d thiết bị nhớ OTP hết hạn, dọn %d phiên bản mẫu thừa, gỡ %d gói ZIP quá hạn.",
                created.size(), totalArchivedRows, cfg.minioActive() ? "MinIO" : "Local",
                deletedRemembered, deletedVersions, purgedExpired
        );

        auditService.recordEvent(
                AuditAction.LOG_ARCHIVE_RUN,
                actor,
                "SYSTEM",
                "LOG_ARCHIVE",
                archiveTypeFilter != null ? archiveTypeFilter.toUpperCase() : "ALL",
                msg
        );
        log.info("[LogArchiveService] {}", msg);

        return new ArchiveRunResultDto(now, actor, created, deletedRemembered, deletedVersions, purgedExpired, msg);
    }

    public int purgeExpiredMinioArchives(Instant now) {
        List<LogArchiveBatch> expired = batchRepository.findByStatusAndRetainedUntilBefore("COMPLETED", now);
        if (expired == null || expired.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (LogArchiveBatch batch : expired) {
            boolean deleted = storageService.deleteArchiveObject(batch.getStorageType(), batch.getBucketName(), batch.getObjectKey());
            if (deleted) {
                batch.setStatus("EXPIRED_PURGED");
                batch.setPurgedAt(now);
                batchRepository.save(batch);
                count++;
            }
        }
        return count;
    }

    private LogArchiveBatch archiveAccessLogs(Instant now, int hotDays, int minioDays, int batchSize, String actor) {
        Instant cutoff = computeCutoff(now, hotDays);
        if (accessLogRepository.countByAuthenticatedAtBefore(cutoff) == 0) {
            return null;
        }
        Path tempZip = null;
        try {
            tempZip = Files.createTempFile("archive_access_logs_", ".zip");
            Instant lastCreatedAt = java.time.Instant.EPOCH;
            long count = 0L;
            Instant minTs = null;
            Instant maxTs = null;
            List<UUID> archivedIds = new java.util.ArrayList<>();

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (ZipOutputStream zos = new ZipOutputStream(new DigestOutputStream(Files.newOutputStream(tempZip), digest));
                 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(zos, StandardCharsets.UTF_8))) {
                zos.putNextEntry(new ZipEntry("access_logs_" + formatPeriod(cutoff) + ".csv"));
                writer.write('\uFEFF');
                writer.write("id,session_id,session_token,client_mac,client_ip,location_id,location_name,phone_number,authenticated_at,disconnected_at,duration_seconds,bytes_in,bytes_out,termination_reason,retained_until,created_at\n");

                while (true) {
                    List<AccessLogRetention> chunk = accessLogRepository.findArchiveChunk(cutoff, lastCreatedAt, PageRequest.of(0, batchSize));
                    if (chunk.isEmpty()) break;
                    if (openSearchLogService != null && openSearchLogService.isEnabled()) {
                        try {
                            openSearchLogService.bulkIndexBatch(chunk);
                        } catch (Exception osEx) {
                            log.warn("[LogArchiveService] OpenSearch backfill before archive failed (non-blocking): {}", osEx.getMessage());
                        }
                    }
                    for (AccessLogRetention row : chunk) {
                        lastCreatedAt = row.getAuthenticatedAt();
                        archivedIds.add(row.getId());
                        count++;
                        minTs = minInstant(minTs, row.getAuthenticatedAt());
                        maxTs = maxInstant(maxTs, row.getAuthenticatedAt());

                        writer.write(csvLine(
                                row.getId(), row.getSessionId(), row.getSessionToken(),
                                row.getClientMac(), row.getClientIp(), row.getLocationId(),
                                row.getLocationName(), row.getPhoneNumber(), row.getAuthenticatedAt(),
                                row.getDisconnectedAt(), row.getDurationSeconds(), row.getBytesIn(),
                                row.getBytesOut(), row.getTerminationReason(), row.getRetainedUntil(),
                                row.getCreatedAt()
                        ));
                    }
                    if (chunk.size() < batchSize) break;
                }
                writer.flush();
                zos.closeEntry();
            }

            if (count == 0) return null;

            String sha256 = HexFormat.of().formatHex(digest.digest());
            String objectKey = buildObjectKey(ArchiveType.ACCESS_LOG, now, cutoff);
            ArchiveObjectRef ref = storageService.storeArchiveFile(tempZip, objectKey, "application/zip");

            LogArchiveBatch saved = saveBatchRecord(
                    ArchiveType.ACCESS_LOG, cutoff, minTs, maxTs, count, ref, sha256,
                    now.plus(minioDays, ChronoUnit.DAYS), actor
            );
            deleteInChunks(archivedIds, batchSize, accessLogRepository::deleteByIds);
            return saved;
        } catch (Exception e) {
            throw new IllegalStateException("Lỗi khi nén và lưu Nhật ký truy cập: " + e.getMessage(), e);
        } finally {
            deleteTempQuietly(tempZip);
        }
    }

    private LogArchiveBatch archiveGatewayTransactions(Instant now, int hotDays, int minioDays, int batchSize, String actor) {
        Instant cutoff = computeCutoff(now, hotDays);
        if (gatewayTxRepository.countByCreatedAtBefore(cutoff) == 0) {
            return null;
        }
        Path tempZip = null;
        try {
            tempZip = Files.createTempFile("archive_gateway_tx_", ".zip");
            Instant lastCreatedAt = java.time.Instant.EPOCH;
            long count = 0L;
            Instant minTs = null;
            Instant maxTs = null;
            List<UUID> archivedIds = new java.util.ArrayList<>();

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (ZipOutputStream zos = new ZipOutputStream(new DigestOutputStream(Files.newOutputStream(tempZip), digest));
                 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(zos, StandardCharsets.UTF_8))) {
                zos.putNextEntry(new ZipEntry("gateway_transactions_" + formatPeriod(cutoff) + ".csv"));
                writer.write('\uFEFF');
                writer.write("id,session_id,operation,adapter_type,is_simulated,success,status_code,error_message,execution_time_ms,created_at,raw_response\n");

                while (true) {
                    List<GatewayTransaction> chunk = gatewayTxRepository.findArchiveChunk(cutoff, lastCreatedAt, PageRequest.of(0, batchSize));
                    if (chunk.isEmpty()) break;
                    for (GatewayTransaction row : chunk) {
                        lastCreatedAt = row.getCreatedAt();
                        archivedIds.add(row.getId());
                        count++;
                        minTs = minInstant(minTs, row.getCreatedAt());
                        maxTs = maxInstant(maxTs, row.getCreatedAt());

                        writer.write(csvLine(
                                row.getId(), row.getSessionId(), row.getOperation(),
                                row.getAdapterType(), row.isSimulated(), row.isSuccess(),
                                row.getStatusCode(), row.getErrorMessage(), row.getExecutionTimeMs(),
                                row.getCreatedAt(), row.getRawResponse()
                        ));
                    }
                    if (chunk.size() < batchSize) break;
                }
                writer.flush();
                zos.closeEntry();
            }

            if (count == 0) return null;

            String sha256 = HexFormat.of().formatHex(digest.digest());
            String objectKey = buildObjectKey(ArchiveType.GATEWAY_TX, now, cutoff);
            ArchiveObjectRef ref = storageService.storeArchiveFile(tempZip, objectKey, "application/zip");

            LogArchiveBatch saved = saveBatchRecord(
                    ArchiveType.GATEWAY_TX, cutoff, minTs, maxTs, count, ref, sha256,
                    now.plus(minioDays, ChronoUnit.DAYS), actor
            );
            deleteInChunks(archivedIds, batchSize, gatewayTxRepository::deleteByIds);
            return saved;
        } catch (Exception e) {
            throw new IllegalStateException("Lỗi khi nén và lưu Giao dịch Gateway: " + e.getMessage(), e);
        } finally {
            deleteTempQuietly(tempZip);
        }
    }

    private LogArchiveBatch archiveAuditEvents(Instant now, int hotDays, int minioDays, int batchSize, String actor) {
        Instant cutoff = computeCutoff(now, hotDays);
        if (auditEventRepository.countByCreatedAtBefore(cutoff) == 0) {
            return null;
        }
        Path tempZip = null;
        try {
            tempZip = Files.createTempFile("archive_audit_events_", ".zip");
            Instant lastCreatedAt = java.time.Instant.EPOCH;
            long count = 0L;
            Instant minTs = null;
            Instant maxTs = null;
            List<UUID> archivedIds = new java.util.ArrayList<>();

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (ZipOutputStream zos = new ZipOutputStream(new DigestOutputStream(Files.newOutputStream(tempZip), digest));
                 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(zos, StandardCharsets.UTF_8))) {
                zos.putNextEntry(new ZipEntry("audit_events_" + formatPeriod(cutoff) + ".csv"));
                writer.write('\uFEFF');
                writer.write("id,action,actor_username,client_ip,target_type,target_id,details,created_at\n");

                while (true) {
                    List<AuditEvent> chunk = auditEventRepository.findArchiveChunk(cutoff, lastCreatedAt, PageRequest.of(0, batchSize));
                    if (chunk.isEmpty()) break;
                    for (AuditEvent row : chunk) {
                        lastCreatedAt = row.getCreatedAt();
                        archivedIds.add(row.getId());
                        count++;
                        minTs = minInstant(minTs, row.getCreatedAt());
                        maxTs = maxInstant(maxTs, row.getCreatedAt());

                        writer.write(csvLine(
                                row.getId(), row.getAction(), row.getActorUsername(),
                                row.getClientIp(), row.getTargetType(), row.getTargetId(),
                                row.getDetails(), row.getCreatedAt()
                        ));
                    }
                    if (chunk.size() < batchSize) break;
                }
                writer.flush();
                zos.closeEntry();
            }

            if (count == 0) return null;

            String sha256 = HexFormat.of().formatHex(digest.digest());
            String objectKey = buildObjectKey(ArchiveType.AUDIT_EVENT, now, cutoff);
            ArchiveObjectRef ref = storageService.storeArchiveFile(tempZip, objectKey, "application/zip");

            LogArchiveBatch saved = saveBatchRecord(
                    ArchiveType.AUDIT_EVENT, cutoff, minTs, maxTs, count, ref, sha256,
                    now.plus(minioDays, ChronoUnit.DAYS), actor
            );
            deleteInChunks(archivedIds, batchSize, auditEventRepository::deleteByIds);
            return saved;
        } catch (Exception e) {
            throw new IllegalStateException("Lỗi khi nén và lưu Nhật ký kiểm toán: " + e.getMessage(), e);
        } finally {
            deleteTempQuietly(tempZip);
        }
    }

    private record StatsKey(LocalDate date, UUID locationId, SessionStatus status) {}

    private static class StatsDelta {
        long count = 0L;
        long bytes = 0L;
    }

    private LogArchiveBatch archiveGuestSessions(Instant now, int hotDays, int minioDays, int batchSize, String actor) {
        Instant cutoff = computeCutoff(now, hotDays);
        if (guestSessionRepository.countArchivableSessionsBefore(cutoff) == 0) {
            return null;
        }
        ZoneId zone = getZone();
        Path tempZip = null;
        try {
            tempZip = Files.createTempFile("archive_guest_sessions_", ".zip");
            Instant lastCreatedAt = java.time.Instant.EPOCH;
            long count = 0L;
            Instant minTs = null;
            Instant maxTs = null;
            List<UUID> archivedIds = new java.util.ArrayList<>();
            Map<StatsKey, StatsDelta> statsRollup = new HashMap<>();

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (ZipOutputStream zos = new ZipOutputStream(new DigestOutputStream(Files.newOutputStream(tempZip), digest));
                 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(zos, StandardCharsets.UTF_8))) {
                zos.putNextEntry(new ZipEntry("guest_sessions_" + formatPeriod(cutoff) + ".csv"));
                writer.write('\uFEFF');
                writer.write("id,session_token,location_id,location_name,device_id,mac_address,ip_address,guest_name,guest_contact,status,authorized_at,expires_at,revoked_at,revoked_by,revoke_reason,failure_reason,bytes_downloaded,bytes_uploaded,created_at\n");

                while (true) {
                    List<Object[]> chunk = guestSessionRepository.findArchivableSessionChunk(cutoff, lastCreatedAt, PageRequest.of(0, batchSize));
                    if (chunk.isEmpty()) break;
                    for (Object[] r : chunk) {
                        UUID id = (UUID) r[0];
                        UUID locId = (UUID) r[2];
                        SessionStatus status = (SessionStatus) r[9];
                        Long dl = r[16] != null ? ((Number) r[16]).longValue() : 0L;
                        Long ul = r[17] != null ? ((Number) r[17]).longValue() : 0L;
                        Instant createdAt = (Instant) r[18];

                        lastCreatedAt = createdAt;
                        archivedIds.add(id);
                        count++;
                        minTs = minInstant(minTs, createdAt);
                        maxTs = maxInstant(maxTs, createdAt);

                        if (locId != null && status != null && createdAt != null) {
                            LocalDate d = createdAt.atZone(zone).toLocalDate();
                            StatsKey key = new StatsKey(d, locId, status);
                            StatsDelta delta = statsRollup.computeIfAbsent(key, k -> new StatsDelta());
                            delta.count += 1;
                            delta.bytes += Math.max(0L, dl) + Math.max(0L, ul);
                        }

                        writer.write(csvLine(
                                id, r[1], locId, r[3], r[4], r[5], r[6], r[7], r[8], status,
                                r[10], r[11], r[12], r[13], r[14], r[15], dl, ul, createdAt
                        ));
                    }
                    if (chunk.size() < batchSize) break;
                }
                writer.flush();
                zos.closeEntry();
            }

            if (count == 0) return null;

            String sha256 = HexFormat.of().formatHex(digest.digest());
            String objectKey = buildObjectKey(ArchiveType.GUEST_SESSION, now, cutoff);
            ArchiveObjectRef ref = storageService.storeArchiveFile(tempZip, objectKey, "application/zip");

            // Lưu metadata gói ZIP trước, sau đó chạy transaction: cộng dồn daily_stats -> gỡ FK gateway_transactions -> xóa guest_sessions
            LogArchiveBatch saved = saveBatchRecord(
                    ArchiveType.GUEST_SESSION, cutoff, minTs, maxTs, count, ref, sha256,
                    now.plus(minioDays, ChronoUnit.DAYS), actor
            );

            transactionTemplate.executeWithoutResult(tx -> {
                for (Map.Entry<StatsKey, StatsDelta> entry : statsRollup.entrySet()) {
                    StatsKey key = entry.getKey();
                    StatsDelta delta = entry.getValue();
                    DailyLocationSessionStats stats = dailyStatsRepository
                            .findByStatDateAndLocationIdAndStatus(key.date(), key.locationId(), key.status())
                            .orElseGet(() -> {
                                DailyLocationSessionStats created = new DailyLocationSessionStats();
                                created.setStatDate(key.date());
                                created.setLocationId(key.locationId());
                                created.setStatus(key.status());
                                created.setSessionCount(0L);
                                created.setTotalBytes(0L);
                                return created;
                            });
                    stats.setSessionCount(stats.getSessionCount() + delta.count);
                    stats.setTotalBytes(stats.getTotalBytes() + delta.bytes);
                    stats.setArchivedAt(now);
                    dailyStatsRepository.save(stats);
                }

                int sqlInChunk = Math.min(batchSize, 1000);
                for (int i = 0; i < archivedIds.size(); i += sqlInChunk) {
                    List<UUID> sub = archivedIds.subList(i, Math.min(i + sqlInChunk, archivedIds.size()));
                    gatewayTxRepository.clearSessionReferences(sub);
                    guestSessionRepository.deleteByIds(sub);
                }
            });

            return saved;
        } catch (Exception e) {
            throw new IllegalStateException("Lỗi khi nén và lưu Phiên truy cập: " + e.getMessage(), e);
        } finally {
            deleteTempQuietly(tempZip);
        }
    }

    private int cleanupExcessTemplateVersions(int maxVersionsPerTemplate) {
        if (maxVersionsPerTemplate < 1) return 0;
        int deleted = 0;
        for (UUID templateId : templateVersionRepository.findDistinctTemplateIds()) {
            List<PortalTemplateVersion> versions = templateVersionRepository.findByTemplateIdOrderByVersionNumberDesc(templateId);
            if (versions.size() > maxVersionsPerTemplate) {
                List<UUID> idsToDelete = versions.subList(maxVersionsPerTemplate, versions.size())
                        .stream()
                        .map(PortalTemplateVersion::getId)
                        .toList();
                deleted += templateVersionRepository.deleteByIds(idsToDelete);
            }
        }
        return deleted;
    }

    private LogArchiveBatch saveBatchRecord(
            ArchiveType type,
            Instant cutoff,
            Instant windowStart,
            Instant windowEnd,
            long recordCount,
            ArchiveObjectRef ref,
            String sha256,
            Instant retainedUntil,
            String triggeredBy
    ) {
        LogArchiveBatch batch = new LogArchiveBatch();
        batch.setArchiveType(type.name());
        batch.setPeriodKey(formatPeriod(cutoff));
        batch.setCutoffAt(cutoff);
        batch.setWindowStart(windowStart);
        batch.setWindowEnd(windowEnd);
        batch.setRecordCount(recordCount);
        batch.setZipSizeBytes(ref.sizeBytes());
        batch.setStorageType(ref.storageType());
        batch.setBucketName(ref.bucketName());
        batch.setObjectKey(ref.objectKey());
        batch.setChecksumSha256(sha256);
        batch.setRetainedUntil(retainedUntil);
        batch.setStatus("COMPLETED");
        batch.setTriggeredBy(triggeredBy);
        batch.setCreatedAt(Instant.now());
        return batchRepository.save(batch);
    }

    private void deleteInChunks(List<UUID> ids, int batchSize, java.util.function.Function<List<UUID>, Integer> deleter) {
        int sqlInChunk = Math.min(Math.max(1, batchSize), 1000);
        for (int i = 0; i < ids.size(); i += sqlInChunk) {
            List<UUID> sub = ids.subList(i, Math.min(i + sqlInChunk, ids.size()));
            deleter.apply(sub);
        }
    }

    private Set<ArchiveType> resolveTargets(String filter) {
        if (filter == null || filter.isBlank() || "ALL".equalsIgnoreCase(filter.trim())) {
            return EnumSet.allOf(ArchiveType.class);
        }
        try {
            return EnumSet.of(ArchiveType.valueOf(filter.trim().toUpperCase()));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Loại dữ liệu nén không hợp lệ: " + filter);
        }
    }

    private Instant computeCutoff(Instant now, int hotDays) {
        return now.minus(Math.max(0, hotDays), ChronoUnit.DAYS);
    }

    private String formatPeriod(Instant instant) {
        return instant.atZone(getZone()).format(PERIOD_FMT);
    }

    private String buildObjectKey(ArchiveType type, Instant now, Instant cutoff) {
        ZonedDateTime cutZ = cutoff.atZone(getZone());
        String year = String.valueOf(cutZ.getYear());
        String month = String.format("%02d", cutZ.getMonthValue());
        String stamp = now.atZone(getZone()).format(TS_FILE_FMT);
        return String.format("archives/%s/%s/%s/%s_%s_%s.zip",
                type.getFolderSlug(), year, month, type.getFolderSlug(), formatPeriod(cutoff), stamp);
    }

    private Instant minInstant(Instant current, Instant candidate) {
        if (candidate == null) return current;
        return (current == null || candidate.isBefore(current)) ? candidate : current;
    }

    private Instant maxInstant(Instant current, Instant candidate) {
        if (candidate == null) return current;
        return (current == null || candidate.isAfter(current)) ? candidate : current;
    }

    private void deleteTempQuietly(Path path) {
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {}
        }
    }

    private String csvLine(Object... cols) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) sb.append(',');
            Object val = cols[i];
            if (val == null) continue;
            String s = val.toString();
            boolean needQuote = s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r");
            if (needQuote) {
                sb.append('"').append(s.replace("\"", "\"\"")).append('"');
            } else {
                sb.append(s);
            }
        }
        sb.append('\n');
        return sb.toString();
    }

    private boolean resolveBoolean(String key, boolean defaultVal, String fieldName, Map<String, String> sources) {
        Optional<SystemSetting> opt = settingRepository.findBySettingKey(key);
        if (opt.isPresent() && opt.get().getSettingValue() != null && !opt.get().getSettingValue().isBlank()) {
            sources.put(fieldName, "SYSTEM_SETTING");
            return Boolean.parseBoolean(opt.get().getSettingValue().trim());
        }
        sources.put(fieldName, "ENV");
        return defaultVal;
    }

    private int resolveInt(String key, int defaultVal, String fieldName, Map<String, String> sources) {
        Optional<SystemSetting> opt = settingRepository.findBySettingKey(key);
        if (opt.isPresent() && opt.get().getSettingValue() != null && !opt.get().getSettingValue().isBlank()) {
            try {
                int parsed = Integer.parseInt(opt.get().getSettingValue().trim());
                sources.put(fieldName, "SYSTEM_SETTING");
                return Math.max(0, parsed);
            } catch (NumberFormatException ignored) {}
        }
        sources.put(fieldName, "ENV");
        return defaultVal;
    }

    private boolean getBooleanSetting(String key, boolean defaultVal) {
        return settingRepository.findBySettingKey(key)
                .map(s -> s.getSettingValue() != null && !s.getSettingValue().isBlank()
                        ? Boolean.parseBoolean(s.getSettingValue().trim())
                        : defaultVal)
                .orElse(defaultVal);
    }

    private void upsertSetting(String key, String value, String description) {
        SystemSetting setting = settingRepository.findBySettingKey(key)
                .orElseGet(() -> {
                    SystemSetting s = new SystemSetting();
                    s.setSettingKey(key);
                    s.setCategory("ARCHIVE");
                    return s;
                });
        setting.setSettingValue(value);
        setting.setDescription(description);
        setting.setCategory("ARCHIVE");
        setting.setUpdatedAt(Instant.now());
        settingRepository.save(setting);
    }

    /**
     * Tra cứu bổ sung các bản ghi Nhật ký truy cập 12 tháng đã nén ZIP trên MinIO/Storage.
     */
    @Transactional(readOnly = true)
    public List<AccessLogRetentionDto> searchArchivedAccessLogs(
            String clientMac,
            UUID locationId,
            Instant startDate,
            Instant endDate,
            int maxResults
    ) {
        List<LogArchiveBatch> batches = batchRepository
                .searchBatches(ArchiveType.ACCESS_LOG.name(), "COMPLETED", PageRequest.of(0, 36))
                .getContent();
        if (batches.isEmpty()) {
            return List.of();
        }

        String macFilter = (clientMac != null && !clientMac.isBlank()) ? clientMac.trim().toLowerCase() : null;
        int limit = Math.max(1, maxResults);
        List<AccessLogRetentionDto> results = new ArrayList<>();

        for (LogArchiveBatch batch : batches) {
            if (startDate != null && batch.getWindowEnd() != null && batch.getWindowEnd().isBefore(startDate)) {
                continue;
            }
            if (endDate != null && batch.getWindowStart() != null && batch.getWindowStart().isAfter(endDate)) {
                continue;
            }

            try (InputStream raw = storageService.openArchiveStream(batch.getStorageType(), batch.getBucketName(), batch.getObjectKey());
                 ZipInputStream zis = new ZipInputStream(raw, StandardCharsets.UTF_8)) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    BufferedReader reader = new BufferedReader(new InputStreamReader(zis, StandardCharsets.UTF_8));
                    String line;
                    boolean firstLine = true;
                    while ((line = reader.readLine()) != null) {
                        if (firstLine) {
                            firstLine = false;
                            if (line.startsWith("\uFEFF")) {
                                line = line.substring(1);
                            }
                            if (line.startsWith("id,session_id")) {
                                continue;
                            }
                        }
                        if (line.isBlank()) continue;
                        AccessLogRetentionDto dto = parseAccessLogCsvLine(line);
                        if (dto == null) continue;
                        if (macFilter != null && (dto.clientMac() == null || !dto.clientMac().toLowerCase().contains(macFilter))) {
                            continue;
                        }
                        if (locationId != null && !Objects.equals(dto.locationId(), locationId)) {
                            continue;
                        }
                        if (startDate != null && dto.authenticatedAt() != null && dto.authenticatedAt().isBefore(startDate)) {
                            continue;
                        }
                        if (endDate != null && dto.authenticatedAt() != null && dto.authenticatedAt().isAfter(endDate)) {
                            continue;
                        }
                        results.add(dto);
                        if (results.size() >= limit) {
                            return results;
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("[LogArchiveService] Không thể đọc gói ZIP {} từ {}: {}", batch.getObjectKey(), batch.getStorageType(), e.getMessage());
            }
        }
        return results;
    }

    private AccessLogRetentionDto parseAccessLogCsvLine(String line) {
        List<String> cols = parseCsvRow(line);
        if (cols.size() < 16) {
            return null;
        }
        try {
            return new AccessLogRetentionDto(
                    parseUuidOrNull(cols.get(0)),
                    parseUuidOrNull(cols.get(1)),
                    emptyToNull(cols.get(2)),
                    cols.get(3),
                    cols.get(4),
                    parseUuidOrNull(cols.get(5)),
                    emptyToNull(cols.get(6)),
                    emptyToNull(cols.get(7)),
                    parseInstantOrNull(cols.get(8)),
                    parseInstantOrNull(cols.get(9)),
                    parseLongOrDefault(cols.get(10), 0L),
                    parseLongOrDefault(cols.get(11), 0L),
                    parseLongOrDefault(cols.get(12), 0L),
                    emptyToNull(cols.get(13)),
                    parseInstantOrNull(cols.get(14)),
                    parseInstantOrNull(cols.get(15)),
                    "MINIO"
            );
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> parseCsvRow(String line) {
        List<String> cols = new ArrayList<>(16);
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    cols.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(ch);
                }
            }
        }
        cols.add(cur.toString());
        return cols;
    }

    private Long parseLongOrNull(String s) {
        if (s == null || s.isBlank()) return null;
        return Long.parseLong(s.trim());
    }

    private UUID parseUuidOrNull(String s) {
        if (s == null || s.isBlank()) return null;
        try { return UUID.fromString(s.trim()); } catch (IllegalArgumentException e) { return null; }
    }

    private Long parseLongOrDefault(String s, long def) {
        if (s == null || s.isBlank()) return def;
        return Long.parseLong(s.trim());
    }

    private Instant parseInstantOrNull(String s) {
        if (s == null || s.isBlank()) return null;
        return Instant.parse(s.trim());
    }

    private String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
