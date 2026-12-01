package com.wificaptive.archive.scheduler;

import com.wificaptive.archive.service.LogArchiveService;
import com.wificaptive.common.lock.DistributedLockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
public class LogArchiveScheduler {

    private static final Logger log = LoggerFactory.getLogger(LogArchiveScheduler.class);

    private final LogArchiveService archiveService;
    private final DistributedLockService lockService;

    public LogArchiveScheduler(LogArchiveService archiveService, DistributedLockService lockService) {
        this.archiveService = archiveService;
        this.lockService = lockService;
    }

    /**
     * Tiến trình chạy định kỳ cuối tháng (mặc định 02:00 sáng ngày cuối tháng theo múi giờ Asia/Ho_Chi_Minh)
     * Nén dữ liệu cũ thành ZIP, lưu MinIO, chốt thống kê ngày và dọn DB.
     */
    @Scheduled(cron = "${app.archive.cron:0 0 2 L * *}", zone = "${app.archive.zone:Asia/Ho_Chi_Minh}")
    public void runMonthlyArchive() {
        lockService.runWithLock("scheduler:monthly-log-archive", Duration.ofMinutes(30), () -> {
            try {
                archiveService.runArchiveCycle("ALL", null, "SCHEDULER", false);
            } catch (Exception e) {
                log.error("[LogArchiveScheduler] Lỗi khi chạy nén & dọn dữ liệu định kỳ: {}", e.getMessage(), e);
            }
        });
    }

    /**
     * Dọn các gói ZIP trên MinIO đã quá hạn bảo lưu (mặc định 365 ngày với nhật ký pháp lý).
     */
    @Scheduled(cron = "${app.archive.purge-expired-cron:0 30 3 * * *}", zone = "${app.archive.zone:Asia/Ho_Chi_Minh}")
    public void purgeExpiredArchives() {
        lockService.runWithLock("scheduler:purge-expired-minio-archives", Duration.ofMinutes(15), () -> {
            try {
                int purged = archiveService.purgeExpiredMinioArchives(Instant.now());
                if (purged > 0) {
                    log.info("[LogArchiveScheduler] Đã gỡ {} gói ZIP lưu trữ quá hạn trên MinIO.", purged);
                }
            } catch (Exception e) {
                log.error("[LogArchiveScheduler] Lỗi khi dọn gói ZIP quá hạn trên MinIO: {}", e.getMessage(), e);
            }
        });
    }
}
