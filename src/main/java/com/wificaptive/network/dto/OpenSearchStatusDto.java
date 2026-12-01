package com.wificaptive.network.dto;

public record OpenSearchStatusDto(
        boolean enabled,
        boolean reachable,
        String endpoint,
        String indexPrefix,
        String clusterStatus,
        long indexedDocumentCount,
        int retentionDays,
        String message
) {
}
