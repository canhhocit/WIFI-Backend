package com.wificaptive.archive.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "app.archive")
public class LogArchiveProperties {

    private boolean enabled = true;
    private String cron = "0 0 2 L * *";
    private String purgeExpiredCron = "0 30 3 * * *";
    private String zone = "Asia/Ho_Chi_Minh";
    private int batchSize = 2000;

    private int accessLogHotDays = 30;
    private int accessLogMinioDays = 365;

    private int gatewayTxHotDays = 15;
    private int gatewayTxMinioDays = 180;

    private int auditEventHotDays = 30;
    private int auditEventMinioDays = 365;

    private int guestSessionHotDays = 30;
    private int guestSessionMinioDays = 365;

    private int rememberedDeviceGraceDays = 7;
    private int portalTemplateMaxVersions = 20;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getCron() {
        return cron;
    }

    public void setCron(String cron) {
        this.cron = cron;
    }

    public String getPurgeExpiredCron() {
        return purgeExpiredCron;
    }

    public void setPurgeExpiredCron(String purgeExpiredCron) {
        this.purgeExpiredCron = purgeExpiredCron;
    }

    public String getZone() {
        return zone;
    }

    public void setZone(String zone) {
        this.zone = zone;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getAccessLogHotDays() {
        return accessLogHotDays;
    }

    public void setAccessLogHotDays(int accessLogHotDays) {
        this.accessLogHotDays = accessLogHotDays;
    }

    public int getAccessLogMinioDays() {
        return accessLogMinioDays;
    }

    public void setAccessLogMinioDays(int accessLogMinioDays) {
        this.accessLogMinioDays = accessLogMinioDays;
    }

    public int getGatewayTxHotDays() {
        return gatewayTxHotDays;
    }

    public void setGatewayTxHotDays(int gatewayTxHotDays) {
        this.gatewayTxHotDays = gatewayTxHotDays;
    }

    public int getGatewayTxMinioDays() {
        return gatewayTxMinioDays;
    }

    public void setGatewayTxMinioDays(int gatewayTxMinioDays) {
        this.gatewayTxMinioDays = gatewayTxMinioDays;
    }

    public int getAuditEventHotDays() {
        return auditEventHotDays;
    }

    public void setAuditEventHotDays(int auditEventHotDays) {
        this.auditEventHotDays = auditEventHotDays;
    }

    public int getAuditEventMinioDays() {
        return auditEventMinioDays;
    }

    public void setAuditEventMinioDays(int auditEventMinioDays) {
        this.auditEventMinioDays = auditEventMinioDays;
    }

    public int getGuestSessionHotDays() {
        return guestSessionHotDays;
    }

    public void setGuestSessionHotDays(int guestSessionHotDays) {
        this.guestSessionHotDays = guestSessionHotDays;
    }

    public int getGuestSessionMinioDays() {
        return guestSessionMinioDays;
    }

    public void setGuestSessionMinioDays(int guestSessionMinioDays) {
        this.guestSessionMinioDays = guestSessionMinioDays;
    }

    public int getRememberedDeviceGraceDays() {
        return rememberedDeviceGraceDays;
    }

    public void setRememberedDeviceGraceDays(int rememberedDeviceGraceDays) {
        this.rememberedDeviceGraceDays = rememberedDeviceGraceDays;
    }

    public int getPortalTemplateMaxVersions() {
        return portalTemplateMaxVersions;
    }

    public void setPortalTemplateMaxVersions(int portalTemplateMaxVersions) {
        this.portalTemplateMaxVersions = portalTemplateMaxVersions;
    }
}
