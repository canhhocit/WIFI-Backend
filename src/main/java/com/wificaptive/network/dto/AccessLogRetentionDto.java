package com.wificaptive.network.dto;
import java.util.UUID;

import com.wificaptive.network.entity.AccessLogRetention;
import java.time.Instant;

public record AccessLogRetentionDto(
        UUID id,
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
        String terminationReason,
        Instant retainedUntil,
        Instant createdAt,
        String dataSource
) {
    public AccessLogRetentionDto(
            UUID id,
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
            String terminationReason,
            Instant retainedUntil,
            Instant createdAt
    ) {
        this(id, sessionId, sessionToken, clientMac, clientIp, locationId, locationName, phoneNumber,
                authenticatedAt, disconnectedAt, durationSeconds, bytesIn, bytesOut, terminationReason,
                retainedUntil, createdAt, "DB");
    }

    public AccessLogRetentionDto withDataSource(String source) {
        return new AccessLogRetentionDto(
                id, sessionId, sessionToken, clientMac, clientIp, locationId, locationName, phoneNumber,
                authenticatedAt, disconnectedAt, durationSeconds, bytesIn, bytesOut, terminationReason,
                retainedUntil, createdAt, source
        );
    }

    public static AccessLogRetentionDto fromEntity(AccessLogRetention log) {
        return new AccessLogRetentionDto(
                log.getId(),
                log.getSessionId(),
                log.getSessionToken(),
                log.getClientMac(),
                log.getClientIp(),
                log.getLocationId(),
                log.getLocationName(),
                log.getPhoneNumber(),
                log.getAuthenticatedAt(),
                log.getDisconnectedAt(),
                log.getDurationSeconds(),
                log.getBytesIn(),
                log.getBytesOut(),
                log.getTerminationReason(),
                log.getRetainedUntil(),
                log.getCreatedAt(),
                "DB"
        );
    }
}

