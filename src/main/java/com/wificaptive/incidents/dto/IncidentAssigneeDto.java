package com.wificaptive.incidents.dto;
import java.util.UUID;

public record IncidentAssigneeDto(
        UUID id,
        String username,
        String fullName,
        String role,
        String roleLabel,
        String unitGroup
) {}
