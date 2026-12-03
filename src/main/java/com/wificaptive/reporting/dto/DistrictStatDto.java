package com.wificaptive.reporting.dto;

import java.util.UUID;

public record DistrictStatDto(
        UUID districtId,
        String districtName,
        int totalLocations,
        int onlineLocations,
        double availabilityPercent,
        long totalSessions,
        double totalDataGb,
        int totalIncidents,
        double slaCompliancePercent
) {}
