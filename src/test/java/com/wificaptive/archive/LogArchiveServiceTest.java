package com.wificaptive.archive;

import com.wificaptive.archive.config.LogArchiveProperties;
import com.wificaptive.archive.dto.ArchiveConfigDto;
import com.wificaptive.archive.dto.ArchiveRunResultDto;
import com.wificaptive.archive.dto.UpdateArchiveConfigRequest;
import com.wificaptive.archive.entity.DailyLocationSessionStats;
import com.wificaptive.archive.entity.LogArchiveBatch;
import com.wificaptive.archive.repository.DailyLocationSessionStatsRepository;
import com.wificaptive.archive.repository.LogArchiveBatchRepository;
import com.wificaptive.archive.service.LogArchiveService;
import com.wificaptive.audit.entity.AuditAction;
import com.wificaptive.audit.entity.AuditEvent;
import com.wificaptive.audit.repository.AuditEventRepository;
import com.wificaptive.audit.service.AuditService;
import com.wificaptive.gateway.entity.GatewayTransaction;
import com.wificaptive.gateway.repository.GatewayTransactionRepository;
import com.wificaptive.network.entity.AccessLogRetention;
import com.wificaptive.network.repository.AccessLogRetentionRepository;
import com.wificaptive.portal.template.entity.PortalTemplateVersion;
import com.wificaptive.portal.template.repository.PortalTemplateVersionRepository;
import com.wificaptive.sessions.entity.SessionStatus;
import com.wificaptive.sessions.repository.GuestSessionRepository;
import com.wificaptive.settings.entity.SystemSetting;
import com.wificaptive.settings.repository.SystemSettingRepository;
import com.wificaptive.upload.dto.ArchiveObjectRef;
import com.wificaptive.upload.service.StorageService;
import com.wificaptive.verification.repository.RememberedDeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LogArchiveServiceTest {

    @Mock private StorageService storageService;
    @Mock private LogArchiveBatchRepository batchRepository;
    @Mock private DailyLocationSessionStatsRepository dailyStatsRepository;
    @Mock private AccessLogRetentionRepository accessLogRepository;
    @Mock private GatewayTransactionRepository gatewayTxRepository;
    @Mock private AuditEventRepository auditEventRepository;
    @Mock private GuestSessionRepository guestSessionRepository;
    @Mock private RememberedDeviceRepository rememberedDeviceRepository;
    @Mock private PortalTemplateVersionRepository templateVersionRepository;
    @Mock private SystemSettingRepository settingRepository;
    @Mock private AuditService auditService;

    private LogArchiveProperties properties;
    private LogArchiveService archiveService;

    private final PlatformTransactionManager noopTxManager = new PlatformTransactionManager() {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }
        @Override public void commit(TransactionStatus status) {}
        @Override public void rollback(TransactionStatus status) {}
    };

    @BeforeEach
    void setUp() {
        properties = new LogArchiveProperties();
        archiveService = new LogArchiveService(
                properties,
                storageService,
                batchRepository,
                dailyStatsRepository,
                accessLogRepository,
                gatewayTxRepository,
                auditEventRepository,
                guestSessionRepository,
                rememberedDeviceRepository,
                templateVersionRepository,
                settingRepository,
                auditService,
                noopTxManager
        );
    }

    @Test
    void testMonthlyLastDayCronExpressionIsValid() {
        CronExpression cron = CronExpression.parse(properties.getCron());
        assertNotNull(cron);
        assertEquals("0 0 2 L * *", properties.getCron());
    }

    @Test
    void testRunArchiveCycle_ZipsUploadsAggregatesDailyStatsAndDeletesOldData() throws Exception {
        Instant oldTs = Instant.now().minus(45, ChronoUnit.DAYS);

        UUID sessionId = UUID.randomUUID();
        UUID locationId = UUID.randomUUID();

        // Prepare GatewayTransaction
        GatewayTransaction tx = new GatewayTransaction(sessionId, "AUTHORIZE", "GWN_CLOUD", false, true, 200, null, "{\"ok\":1}", 35L);
        tx.setId(UUID.randomUUID());
        tx.setCreatedAt(oldTs);
        when(gatewayTxRepository.countByCreatedAtBefore(any())).thenReturn(1L);
        when(gatewayTxRepository.findArchiveChunk(any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(tx));
        when(gatewayTxRepository.deleteByIds(anyCollection())).thenReturn(1);

        // Prepare AccessLogRetention
        UUID accessLogId = UUID.randomUUID();
        AccessLogRetention accessLog = new AccessLogRetention();
        accessLog.setId(accessLogId);
        accessLog.setSessionId(sessionId);
        accessLog.setClientMac("AA:BB:CC:DD:EE:01");
        accessLog.setClientIp("192.168.80.10");
        accessLog.setLocationId(locationId);
        accessLog.setLocationName("NVH Test");
        accessLog.setAuthenticatedAt(oldTs);
        accessLog.setRetainedUntil(oldTs.plus(365, ChronoUnit.DAYS));
        when(accessLogRepository.countByAuthenticatedAtBefore(any())).thenReturn(1L);
        when(accessLogRepository.findArchiveChunk(any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(accessLog));
        when(accessLogRepository.deleteByIds(anyCollection())).thenReturn(1);

        // Prepare GuestSession projection rows
        Object[] sessRow = new Object[]{
                sessionId, "tok-100", locationId, "NVH Test", UUID.randomUUID(),
                "AA:BB:CC:DD:EE:01", "192.168.80.10", "Nguyen Van A", "0912345678",
                SessionStatus.EXPIRED, oldTs, oldTs.plus(60, ChronoUnit.MINUTES),
                null, null, null, null, 2048L, 1024L, oldTs
        };
        when(guestSessionRepository.countArchivableSessionsBefore(any())).thenReturn(1L);
        when(guestSessionRepository.findArchivableSessionChunk(any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.<Object[]>of(sessRow));
        when(guestSessionRepository.deleteByIds(anyCollection())).thenReturn(1);
        when(dailyStatsRepository.findByStatDateAndLocationIdAndStatus(any(), eq(locationId), eq(SessionStatus.EXPIRED)))
                .thenReturn(Optional.empty());
        when(dailyStatsRepository.save(any(DailyLocationSessionStats.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // Prepare AuditEvent
        UUID auditId = UUID.randomUUID();
        AuditEvent audit = new AuditEvent(AuditAction.DEVICE_SYNC, "admin", "127.0.0.1", "DEVICE", "1", "Sync OK");
        audit.setId(auditId);
        audit.setCreatedAt(oldTs);
        when(auditEventRepository.countByCreatedAtBefore(any())).thenReturn(1L);
        when(auditEventRepository.findArchiveChunk(any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(audit));
        when(auditEventRepository.deleteByIds(anyCollection())).thenReturn(1);

        // RememberedDevice & Template versions cleanup
        when(rememberedDeviceRepository.deleteByBypassOtpUntilBefore(any())).thenReturn(3);
        UUID tplId = UUID.randomUUID();
        UUID v1Id = UUID.randomUUID();
        UUID v2Id = UUID.randomUUID();
        UUID v3Id = UUID.randomUUID();
        PortalTemplateVersion v1 = new PortalTemplateVersion(); v1.setId(v1Id); v1.setTemplateId(tplId); v1.setVersionNumber(3);
        PortalTemplateVersion v2 = new PortalTemplateVersion(); v2.setId(v2Id); v2.setTemplateId(tplId); v2.setVersionNumber(2);
        PortalTemplateVersion v3 = new PortalTemplateVersion(); v3.setId(v3Id); v3.setTemplateId(tplId); v3.setVersionNumber(1);
        properties.setPortalTemplateMaxVersions(2);
        when(templateVersionRepository.findDistinctTemplateIds()).thenReturn(List.of(tplId));
        when(templateVersionRepository.findByTemplateIdOrderByVersionNumberDesc(tplId)).thenReturn(List.of(v1, v2, v3));
        when(templateVersionRepository.deleteByIds(List.of(v3Id))).thenReturn(1);

        // Capture uploaded ZIP content in memory before temp file is deleted
        Map<String, byte[]> capturedZips = new LinkedHashMap<>();
        when(storageService.isMinioActive()).thenReturn(true);
        when(storageService.storeArchiveFile(any(Path.class), anyString(), eq("application/zip")))
                .thenAnswer(inv -> {
                    Path p = inv.getArgument(0);
                    String key = inv.getArgument(1);
                    byte[] bytes = Files.readAllBytes(p);
                    capturedZips.put(key, bytes);
                    return new ArchiveObjectRef("MINIO", "wifi-haiphong", key, bytes.length);
                });
        when(batchRepository.save(any(LogArchiveBatch.class))).thenAnswer(inv -> {
            LogArchiveBatch b = inv.getArgument(0);
            b.setId(UUID.randomUUID());
            return b;
        });

        ArchiveRunResultDto result = archiveService.runArchiveCycle("ALL", null, "superadmin", false);

        assertEquals(4, result.createdBatches().size());
        assertEquals(3, result.deletedRememberedDevices());
        assertEquals(1, result.deletedTemplateVersions());
        assertEquals(4, capturedZips.size());

        // Inspect each generated ZIP to confirm valid CSV content
        for (byte[] zipBytes : capturedZips.values()) {
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                ZipEntry entry = zis.getNextEntry();
                assertNotNull(entry);
                assertTrue(entry.getName().endsWith(".csv"));
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                zis.transferTo(out);
                String csv = out.toString(StandardCharsets.UTF_8);
                assertTrue(csv.lines().count() >= 2, "CSV should contain header + at least 1 data row");
            }
        }

        // Verify daily stats accumulated 1 session and 3072 bytes (2048 + 1024)
        ArgumentCaptor<DailyLocationSessionStats> statsCap = ArgumentCaptor.forClass(DailyLocationSessionStats.class);
        verify(dailyStatsRepository).save(statsCap.capture());
        assertEquals(1L, statsCap.getValue().getSessionCount());
        assertEquals(3072L, statsCap.getValue().getTotalBytes());
        assertEquals(SessionStatus.EXPIRED, statsCap.getValue().getStatus());

        // Verify FK detachment runs strictly BEFORE guest session deletion
        InOrder inOrder = inOrder(gatewayTxRepository, guestSessionRepository);
        inOrder.verify(gatewayTxRepository).clearSessionReferences(List.of(sessionId));
        inOrder.verify(guestSessionRepository).deleteByIds(List.of(sessionId));

        verify(accessLogRepository).deleteByIds(List.of(accessLogId));
        verify(auditEventRepository).deleteByIds(List.of(auditId));
    }

    @Test
    void testRunArchiveCycle_DoesNotDeleteDbWhenMinioUploadFails() {
        Instant oldTs = Instant.now().minus(45, ChronoUnit.DAYS);
        AccessLogRetention accessLog = new AccessLogRetention();
        accessLog.setId(UUID.randomUUID());
        accessLog.setClientMac("AA:BB:CC:DD:EE:99");
        accessLog.setClientIp("192.168.80.99");
        accessLog.setAuthenticatedAt(oldTs);
        accessLog.setRetainedUntil(oldTs.plus(365, ChronoUnit.DAYS));

        when(accessLogRepository.countByAuthenticatedAtBefore(any())).thenReturn(1L);
        when(accessLogRepository.findArchiveChunk(any(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(accessLog));
        when(storageService.storeArchiveFile(any(Path.class), anyString(), eq("application/zip")))
                .thenThrow(new IllegalStateException("MinIO unreachable"));

        assertThrows(IllegalStateException.class,
                () -> archiveService.runArchiveCycle("ACCESS_LOG", 30, "admin", true));

        // Crucially: DB records must NEVER be deleted when upload fails!
        verify(accessLogRepository, never()).deleteByIds(anyCollection());
        verify(batchRepository, never()).save(any());
    }

    @Test
    void testConfig_EnvDefaultAndSystemSettingOverride() {
        Map<String, SystemSetting> store = new HashMap<>();
        when(settingRepository.findBySettingKey(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0))));
        when(settingRepository.save(any(SystemSetting.class)))
                .thenAnswer(inv -> {
                    SystemSetting s = inv.getArgument(0);
                    store.put(s.getSettingKey(), s);
                    return s;
                });
        doAnswer(inv -> {
            SystemSetting s = inv.getArgument(0);
            store.remove(s.getSettingKey());
            return null;
        }).when(settingRepository).delete(any(SystemSetting.class));

        ArchiveConfigDto initial = archiveService.getEffectiveConfig();
        assertEquals(30, initial.accessLogHotDays());
        assertEquals("ENV", initial.sources().get("accessLogHotDays"));

        UpdateArchiveConfigRequest req = new UpdateArchiveConfigRequest();
        req.setAccessLogHotDays(7);
        req.setGuestSessionHotDays(10);
        ArchiveConfigDto updated = archiveService.updateConfig(req, "admin");

        assertEquals(7, updated.accessLogHotDays());
        assertEquals("SYSTEM_SETTING", updated.sources().get("accessLogHotDays"));
        assertEquals(10, updated.guestSessionHotDays());
        assertEquals("SYSTEM_SETTING", updated.sources().get("guestSessionHotDays"));

        ArchiveConfigDto reset = archiveService.resetConfigOverrides("admin");
        assertEquals(30, reset.accessLogHotDays());
        assertEquals("ENV", reset.sources().get("accessLogHotDays"));
    }

    @Test
    void testPurgeExpiredMinioArchives_DeletesFromStorageAndMarksPurged() {
        LogArchiveBatch batch = new LogArchiveBatch();
        batch.setId(UUID.randomUUID());
        batch.setStorageType("MINIO");
        batch.setBucketName("wifi-haiphong");
        batch.setObjectKey("archives/access-logs/2025/10/old.zip");
        batch.setStatus("COMPLETED");
        batch.setRetainedUntil(Instant.now().minus(1, ChronoUnit.DAYS));

        when(batchRepository.findByStatusAndRetainedUntilBefore(eq("COMPLETED"), any()))
                .thenReturn(List.of(batch));
        when(storageService.deleteArchiveObject("MINIO", "wifi-haiphong", "archives/access-logs/2025/10/old.zip"))
                .thenReturn(true);

        int purged = archiveService.purgeExpiredMinioArchives(Instant.now());
        assertEquals(1, purged);
        assertEquals("EXPIRED_PURGED", batch.getStatus());
        assertNotNull(batch.getPurgedAt());
        verify(batchRepository).save(batch);
    }
}
