package com.wificaptive.archive.dto;
import java.util.UUID;

import com.wificaptive.archive.entity.ArchiveType;
import com.wificaptive.archive.entity.LogArchiveBatch;

import java.time.Instant;

public record LogArchiveBatchDto(
        UUID id,
        String archiveType,
        String archiveTypeLabel,
        String periodKey,
        Instant cutoffAt,
        Instant windowStart,
        Instant windowEnd,
        Long recordCount,
        Long zipSizeBytes,
        String storageType,
        String bucketName,
        String objectKey,
        String checksumSha256,
        Instant retainedUntil,
        String status,
        String triggeredBy,
        Instant createdAt,
        Instant purgedAt
) {
    public static LogArchiveBatchDto from(LogArchiveBatch b) {
        String label = b.getArchiveType();
        try {
            label = ArchiveType.valueOf(b.getArchiveType()).getDisplayName();
        } catch (Exception ignored) {}
        return new LogArchiveBatchDto(
                b.getId(),
                b.getArchiveType(),
                label,
                b.getPeriodKey(),
                b.getCutoffAt(),
                b.getWindowStart(),
                b.getWindowEnd(),
                b.getRecordCount(),
                b.getZipSizeBytes(),
                b.getStorageType(),
                b.getBucketName(),
                b.getObjectKey(),
                b.getChecksumSha256(),
                b.getRetainedUntil(),
                b.getStatus(),
                b.getTriggeredBy(),
                b.getCreatedAt(),
                b.getPurgedAt()
        );
    }
}
