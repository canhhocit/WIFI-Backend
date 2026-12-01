package com.wificaptive.archive.dto;

import java.time.Instant;
import java.util.List;

public record ArchiveRunResultDto(
        Instant executedAt,
        String triggeredBy,
        List<LogArchiveBatchDto> createdBatches,
        int deletedRememberedDevices,
        int deletedTemplateVersions,
        int purgedExpiredMinioArchives,
        String summaryMessage
) {
}
