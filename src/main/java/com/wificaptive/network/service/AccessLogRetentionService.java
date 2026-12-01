package com.wificaptive.network.service;

import com.wificaptive.common.lock.DistributedLockService;
import com.wificaptive.network.dto.AccessLogRetentionDto;
import com.wificaptive.network.entity.AccessLogRetention;
import com.wificaptive.network.repository.AccessLogRetentionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@Transactional
public class AccessLogRetentionService {

    private static final Logger log = LoggerFactory.getLogger(AccessLogRetentionService.class);

    private final AccessLogRetentionRepository retentionRepository;
    private final DistributedLockService lockService;

    @Autowired(required = false)
    private OpenSearchLogService openSearchLogService;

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

    public AccessLogRetention recordSessionCompletion(
            Long sessionId,
            String sessionToken,
            String clientMac,
            String clientIp,
            Long locationId,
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

        // Legal 12-month retention requirement: retain for at least 365 days
        record.setRetainedUntil(record.getAuthenticatedAt().plus(365, ChronoUnit.DAYS));

        AccessLogRetention saved = retentionRepository.save(record);
        if (openSearchLogService != null) {
            openSearchLogService.enqueue(saved);
        }
        log.info("Recorded 12-month legal access log id {} for session {} (MAC: {}, retained until {})",
                saved.getId(), sessionId, clientMac, saved.getRetainedUntil());
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<AccessLogRetentionDto> searchLogs(
            String clientMac,
            Long locationId,
            Instant startDate,
            Instant endDate,
            Pageable pageable
    ) {
        return searchLogs(clientMac, locationId, startDate, endDate, pageable, "AUTO");
    }

    @Transactional(readOnly = true)
    public Page<AccessLogRetentionDto> searchLogs(
            String clientMac,
            Long locationId,
            Instant startDate,
            Instant endDate,
            Pageable pageable,
            String source
    ) {
        String mode = (source != null && !source.isBlank()) ? source.trim().toUpperCase() : "AUTO";
        if ("OPENSEARCH".equals(mode) && openSearchLogService != null) {
            return openSearchLogService.searchLogs(clientMac, locationId, startDate, endDate, pageable);
        }
        if ("AUTO".equals(mode) && openSearchLogService != null && openSearchLogService.isEnabled()) {
            try {
                return openSearchLogService.searchLogs(clientMac, locationId, startDate, endDate, pageable);
            } catch (Exception e) {
                log.warn("[AccessLogRetentionService] OpenSearch query failed, falling back to PostgreSQL: {}", e.getMessage());
            }
        }

        String cleanMac = (clientMac != null && !clientMac.isBlank()) ? clientMac.trim() : null;
        Instant effectiveStart = startDate != null ? startDate : Instant.ofEpochMilli(0L);
        Instant effectiveEnd = endDate != null ? endDate : Instant.now().plus(3650, ChronoUnit.DAYS);
        return retentionRepository.searchLogs(cleanMac, locationId, effectiveStart, effectiveEnd, pageable)
                .map(AccessLogRetentionDto::fromEntity);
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

