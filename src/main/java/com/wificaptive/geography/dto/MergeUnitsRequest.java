package com.wificaptive.geography.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public class MergeUnitsRequest {

    @NotEmpty(message = "Danh sách đơn vị nguồn sáp nhập không được để trống")
    private List<UUID> sourceUnitIds;

    @NotNull(message = "Đơn vị đích sáp nhập không được để trống")
    private UUID targetUnitId;

    private String notes;

    public MergeUnitsRequest() {}

    public List<UUID> getSourceUnitIds() { return sourceUnitIds; }
    public void setSourceUnitIds(List<UUID> sourceUnitIds) { this.sourceUnitIds = sourceUnitIds; }

    public UUID getTargetUnitId() { return targetUnitId; }
    public void setTargetUnitId(UUID targetUnitId) { this.targetUnitId = targetUnitId; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
