package com.wificaptive.archive.dto;

import jakarta.validation.constraints.Min;

public class UpdateArchiveConfigRequest {

    private Boolean enabled;

    @Min(0)
    private Integer accessLogHotDays;

    @Min(1)
    private Integer accessLogMinioDays;

    @Min(0)
    private Integer gatewayTxHotDays;

    @Min(1)
    private Integer gatewayTxMinioDays;

    @Min(0)
    private Integer auditEventHotDays;

    @Min(1)
    private Integer auditEventMinioDays;

    @Min(0)
    private Integer guestSessionHotDays;

    @Min(1)
    private Integer guestSessionMinioDays;

    @Min(0)
    private Integer rememberedDeviceGraceDays;

    @Min(1)
    private Integer portalTemplateMaxVersions;

    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }

    public Integer getAccessLogHotDays() { return accessLogHotDays; }
    public void setAccessLogHotDays(Integer accessLogHotDays) { this.accessLogHotDays = accessLogHotDays; }

    public Integer getAccessLogMinioDays() { return accessLogMinioDays; }
    public void setAccessLogMinioDays(Integer accessLogMinioDays) { this.accessLogMinioDays = accessLogMinioDays; }

    public Integer getGatewayTxHotDays() { return gatewayTxHotDays; }
    public void setGatewayTxHotDays(Integer gatewayTxHotDays) { this.gatewayTxHotDays = gatewayTxHotDays; }

    public Integer getGatewayTxMinioDays() { return gatewayTxMinioDays; }
    public void setGatewayTxMinioDays(Integer gatewayTxMinioDays) { this.gatewayTxMinioDays = gatewayTxMinioDays; }

    public Integer getAuditEventHotDays() { return auditEventHotDays; }
    public void setAuditEventHotDays(Integer auditEventHotDays) { this.auditEventHotDays = auditEventHotDays; }

    public Integer getAuditEventMinioDays() { return auditEventMinioDays; }
    public void setAuditEventMinioDays(Integer auditEventMinioDays) { this.auditEventMinioDays = auditEventMinioDays; }

    public Integer getGuestSessionHotDays() { return guestSessionHotDays; }
    public void setGuestSessionHotDays(Integer guestSessionHotDays) { this.guestSessionHotDays = guestSessionHotDays; }

    public Integer getGuestSessionMinioDays() { return guestSessionMinioDays; }
    public void setGuestSessionMinioDays(Integer guestSessionMinioDays) { this.guestSessionMinioDays = guestSessionMinioDays; }

    public Integer getRememberedDeviceGraceDays() { return rememberedDeviceGraceDays; }
    public void setRememberedDeviceGraceDays(Integer rememberedDeviceGraceDays) { this.rememberedDeviceGraceDays = rememberedDeviceGraceDays; }

    public Integer getPortalTemplateMaxVersions() { return portalTemplateMaxVersions; }
    public void setPortalTemplateMaxVersions(Integer portalTemplateMaxVersions) { this.portalTemplateMaxVersions = portalTemplateMaxVersions; }
}
