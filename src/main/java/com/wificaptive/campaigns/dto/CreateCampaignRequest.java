package com.wificaptive.campaigns.dto;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;

public class CreateCampaignRequest {

    @NotBlank(message = "Tiêu đề chiến dịch không được để trống")
    private String title;

    private String description;
    private String bannerUrl;
    private List<String> galleryUrls;
    private String videoUrl;
    private String actionUrl;
    private UUID targetAdminUnitId;
    private UUID targetLocationId;
    private int priority = 1;

    @NotNull(message = "Thời gian bắt đầu không được để trống")
    private Instant startTime;

    @NotNull(message = "Thời gian kết thúc không được để trống")
    private Instant endTime;

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getBannerUrl() { return bannerUrl; }
    public void setBannerUrl(String bannerUrl) { this.bannerUrl = bannerUrl; }
    public List<String> getGalleryUrls() { return galleryUrls; }
    public void setGalleryUrls(List<String> galleryUrls) { this.galleryUrls = galleryUrls; }
    public String getVideoUrl() { return videoUrl; }
    public void setVideoUrl(String videoUrl) { this.videoUrl = videoUrl; }
    public String getActionUrl() { return actionUrl; }
    public void setActionUrl(String actionUrl) { this.actionUrl = actionUrl; }
    public UUID getTargetAdminUnitId() { return targetAdminUnitId; }
    public void setTargetAdminUnitId(UUID targetAdminUnitId) { this.targetAdminUnitId = targetAdminUnitId; }
    public UUID getTargetLocationId() { return targetLocationId; }
    public void setTargetLocationId(UUID targetLocationId) { this.targetLocationId = targetLocationId; }
    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }
    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }
    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }
}

