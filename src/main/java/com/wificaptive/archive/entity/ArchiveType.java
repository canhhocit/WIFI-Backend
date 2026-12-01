package com.wificaptive.archive.entity;

public enum ArchiveType {
    ACCESS_LOG("Nhật ký truy cập pháp lý", "access-logs"),
    GATEWAY_TX("Giao dịch Gateway / RADIUS", "gateway-transactions"),
    AUDIT_EVENT("Nhật ký kiểm toán quản trị", "audit-events"),
    GUEST_SESSION("Phiên truy cập công dân", "guest-sessions");

    private final String displayName;
    private final String folderSlug;

    ArchiveType(String displayName, String folderSlug) {
        this.displayName = displayName;
        this.folderSlug = folderSlug;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getFolderSlug() {
        return folderSlug;
    }
}
