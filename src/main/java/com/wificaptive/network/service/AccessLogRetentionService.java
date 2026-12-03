package com.wificaptive.network.service;
import java.util.UUID;

import com.wificaptive.archive.service.LogArchiveService;
import com.wificaptive.common.lock.DistributedLockService;
import com.wificaptive.network.dto.AccessLogRetentionDto;
import com.wificaptive.network.entity.AccessLogRetention;
import com.wificaptive.network.repository.AccessLogRetentionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class AccessLogRetentionService {

    private static final Logger log = LoggerFactory.getLogger(AccessLogRetentionService.class);

    private final AccessLogRetentionRepository retentionRepository;
    private final DistributedLockService lockService;

    @Autowired(required = false)
    private OpenSearchLogService openSearchLogService;

    @Autowired(required = false)
    private LogArchiveService logArchiveService;

    @Autowired
    public AccessLogRetentionService(AccessLogRetentionRepository retentionRepository,
                                     DistributedLockService lockService) {
        this.retentionRepository = retentionRepository;
        this.lockService = lockService;
    }

    public AccessLogRetentionService(AccessLogRetentionRepository retentionRepository) {
        this(retentionRepository, new DistributedLockService(null));
    }

    public void setOpenSearchLogService(OpenSearchLogService openSearchLogService) {
        this.openSearchLogService = openSearchLogService;
    }

    public void setLogArchiveService(LogArchiveService logArchiveService) {
        this.logArchiveService = logArchiveService;
    }

    public AccessLogRetention recordSessionCompletion(
            UUID sessionId,
            String sessionToken,
            String clientMac,
            String clientIp,
            UUID locationId,
            String locationName,
            String phoneNumber,
            Instant authenticatedAt,
            Instant disconnectedAt,
            Long durationSeconds,
            Long bytesIn,
            Long bytesOut,
            String terminationReason
    ) {
        AccessLogRetention record = buildRetentionRecord(
                sessionId, sessionToken, clientMac, clientIp, locationId, locationName,
                phoneNumber, authenticatedAt, disconnectedAt, durationSeconds, bytesIn, bytesOut, terminationReason
        );

        AccessLogRetention saved = retentionRepository.save(record);
        if (openSearchLogService != null) {
            openSearchLogService.enqueue(saved);
        }
        log.info("Recorded 12-month legal access log id {} for session {} (MAC: {}, retained until {})",
                saved.getId(), sessionId, clientMac, saved.getRetainedUntil());
        return saved;
    }

    /**
     * Lưu hàng loạt nhật ký pháp lý 12 tháng bằng một lệnh batch saveAll, tránh N+1 INSERT khi đóng nhiều phiên cùng lúc.
     */
    public List<AccessLogRetention> recordSessionCompletionsBatch(List<AccessLogRetention> records) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        List<AccessLogRetention> saved = retentionRepository.saveAll(records);
        if (openSearchLogService != null && openSearchLogService.isEnabled()) {
            for (AccessLogRetention r : saved) {
                openSearchLogService.enqueue(r);
            }
        }
        log.info("Batch recorded {} 12-month legal access logs", saved.size());
        return saved;
    }

    public AccessLogRetention buildRetentionRecord(
            UUID sessionId,
            String sessionToken,
            String clientMac,
            String clientIp,
            UUID locationId,
            String locationName,
            String phoneNumber,
            Instant authenticatedAt,
            Instant disconnectedAt,
            Long durationSeconds,
            Long bytesIn,
            Long bytesOut,
            String terminationReason
    ) {
        AccessLogRetention record = new AccessLogRetention();
        record.setSessionId(sessionId);
        record.setSessionToken(sessionToken);
        record.setClientMac(clientMac != null ? clientMac.toUpperCase() : "UNKNOWN");
        record.setClientIp(clientIp != null ? clientIp : "0.0.0.0");
        record.setLocationId(locationId);
        record.setLocationName(locationName);
        record.setPhoneNumber(phoneNumber);
        record.setAuthenticatedAt(authenticatedAt != null ? authenticatedAt : Instant.now());
        record.setDisconnectedAt(disconnectedAt != null ? disconnectedAt : Instant.now());
        record.setDurationSeconds(durationSeconds != null ? durationSeconds : 0L);
        record.setBytesIn(bytesIn != null ? bytesIn : 0L);
        record.setBytesOut(bytesOut != null ? bytesOut : 0L);
        record.setTerminationReason(terminationReason != null ? terminationReason : "USER_LOGOUT");
        record.setRetainedUntil(record.getAuthenticatedAt().plus(365, ChronoUnit.DAYS));
        return record;
    }

    @Transactional(readOnly = true)
    public Page<AccessLogRetentionDto> searchLogs(
            String clientMac,
            UUID locationId,
            Instant startDate,
            Instant endDate,
            Pageable pageable
    ) {
        return searchLogs(clientMac, locationId, startDate, endDate, pageable, "AUTO");
    }

    @Transactional(readOnly = true)
    public Page<AccessLogRetentionDto> searchLogs(
            String clientMac,
            UUID locationId,
            Instant startDate,
            Instant endDate,
            Pageable pageable,
            String source
    ) {
        String mode = (source != null && !source.isBlank()) ? source.trim().toUpperCase() : "AUTO";
        if ("OPENSEARCH".equals(mode) && openSearchLogService != null) {
            return openSearchLogService.searchLogs(clientMac, locationId, startDate, endDate, pageable)
                    .map(dto -> dto.withDataSource("OPENSEARCH"));
        }

        String cleanMac = (clientMac != null && !clientMac.isBlank()) ? clientMac.trim() : null;
        Instant effectiveStart = startDate != null ? startDate : Instant.ofEpochMilli(0L);
        Instant effectiveEnd = endDate != null ? endDate : Instant.now().plus(3650, ChronoUnit.DAYS);

        Page<AccessLogRetentionDto> primaryPage = null;
        if ("AUTO".equals(mode) && openSearchLogService != null && openSearchLogService.isEnabled()) {
            try {
                primaryPage = openSearchLogService.searchLogs(clientMac, locationId, startDate, endDate, pageable)
                        .map(dto -> dto.withDataSource("OPENSEARCH"));
            } catch (Exception e) {
                log.warn("[AccessLogRetentionService] OpenSearch query failed, falling back to PostgreSQL: {}", e.getMessage());
            }
        }

        if (!"AUTO".equals(mode) || logArchiveService == null) {
            if (primaryPage != null) {
                return primaryPage;
            }
            return retentionRepository.searchLogs(cleanMac, locationId, effectiveStart, effectiveEnd, pageable)
                    .map(AccessLogRetentionDto::fromEntity);
        }

        // AUTO: Gộp dữ liệu trực tiếp (DB / OpenSearch) + Kho lưu trữ ZIP (MinIO)
        List<AccessLogRetentionDto> archivedRows = logArchiveService.searchArchivedAccessLogs(
                cleanMac, locationId, startDate, endDate, 500
        );
        if (archivedRows.isEmpty()) {
            if (primaryPage != null) {
                return primaryPage;
            }
            return retentionRepository.searchLogs(cleanMac, locationId, effectiveStart, effectiveEnd, pageable)
                    .map(AccessLogRetentionDto::fromEntity);
        }

        int fetchLimit = Math.min(500, Math.max(50, (pageable.getPageNumber() + 1) * pageable.getPageSize() * 2));
        List<AccessLogRetentionDto> hotRows = primaryPage != null
                ? primaryPage.getContent()
                : retentionRepository.searchLogs(
                        cleanMac, locationId, effectiveStart, effectiveEnd,
                        PageRequest.of(0, fetchLimit, pageable.getSort())
                ).map(AccessLogRetentionDto::fromEntity).getContent();

        Map<String, AccessLogRetentionDto> mergedMap = new LinkedHashMap<>();
        for (AccessLogRetentionDto row : hotRows) {
            String key = row.id() != null ? "id:" + row.id() : "tok:" + row.sessionToken() + ":" + row.authenticatedAt();
            mergedMap.putIfAbsent(key, row);
        }
        for (AccessLogRetentionDto row : archivedRows) {
            String key = row.id() != null ? "id:" + row.id() : "tok:" + row.sessionToken() + ":" + row.authenticatedAt();
            mergedMap.putIfAbsent(key, row);
        }

        List<AccessLogRetentionDto> merged = new ArrayList<>(mergedMap.values());
        merged.sort(Comparator.comparing(
                AccessLogRetentionDto::authenticatedAt,
                Comparator.nullsLast(Comparator.reverseOrder())
        ));

        int startIdx = (int) pageable.getOffset();
        int endIdx = Math.min(startIdx + pageable.getPageSize(), merged.size());
        List<AccessLogRetentionDto> pageSlice = startIdx < merged.size() ? merged.subList(startIdx, endIdx) : List.of();
        return new PageImpl<>(pageSlice, pageable, merged.size());
    }

    /**
     * Nightly scheduled purge at 03:00 AM UTC for records exceeding 12 months retention window
     * Uses atomic single bulk SQL delete to avoid JVM Heap Out-Of-Memory and row-by-row DB locking.
     * Wrapped in a distributed lock to prevent concurrent cluster-wide execution.
     */
    @Scheduled(cron = "0 0 3 * * *")
    public void purgeExpiredRetentionLogs() {
        lockService.runWithLock("scheduler:access-log-purge", Duration.ofMinutes(30), () -> {
            Instant now = Instant.now();
            int deleted = retentionRepository.deleteByRetainedUntilBefore(now);
            if (deleted > 0) {
                log.info("Purged {} expired access log records older than 12 months legal retention window via bulk delete.", deleted);
            }
        });
    }
}

