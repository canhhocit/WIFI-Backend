package com.wificaptive.archive.dto;

import java.util.Map;

public record ArchiveConfigDto(
        boolean enabled,
        String cron,
        String purgeExpiredCron,
        int batchSize,
        boolean minioActive,
        int accessLogHotDays,
        int accessLogMinioDays,
        int gatewayTxHotDays,
        int gatewayTxMinioDays,
        int auditEventHotDays,
        int auditEventMinioDays,
        int guestSessionHotDays,
        int guestSessionMinioDays,
        int rememberedDeviceGraceDays,
        int portalTemplateMaxVersions,
        Map<String, String> sources,
        Map<String, Long> tableCounts
) {
}
