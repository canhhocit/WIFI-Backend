package com.wificaptive.network.dto;

public record OpenSearchSyncResultDto(
        boolean enabled,
        long totalScanned,
        long totalIndexed,
        String message
) {
}
