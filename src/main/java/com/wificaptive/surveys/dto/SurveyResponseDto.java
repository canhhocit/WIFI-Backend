package com.wificaptive.surveys.dto;
import java.util.UUID;

import com.wificaptive.surveys.entity.SurveyResponse;
import java.time.Instant;

public class SurveyResponseDto {
    private UUID id;
    private UUID surveyId;
    private UUID locationId;
    private String locationName;
    private String clientMac;
    private String answersJson;
    private Instant submittedAt;

    public static SurveyResponseDto from(SurveyResponse r) {
        SurveyResponseDto dto = new SurveyResponseDto();
        dto.setId(r.getId());
        dto.setSurveyId(r.getSurveyId());
        dto.setLocationId(r.getLocationId());
        dto.setClientMac(r.getClientMac());
        dto.setAnswersJson(r.getAnswersJson());
        dto.setSubmittedAt(r.getSubmittedAt());
        return dto;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getSurveyId() { return surveyId; }
    public void setSurveyId(UUID surveyId) { this.surveyId = surveyId; }
    public UUID getLocationId() { return locationId; }
    public void setLocationId(UUID locationId) { this.locationId = locationId; }
    public String getLocationName() { return locationName; }
    public void setLocationName(String locationName) { this.locationName = locationName; }
    public String getClientMac() { return clientMac; }
    public void setClientMac(String clientMac) { this.clientMac = clientMac; }
    public String getAnswersJson() { return answersJson; }
    public void setAnswersJson(String answersJson) { this.answersJson = answersJson; }
    public Instant getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(Instant submittedAt) { this.submittedAt = submittedAt; }
}

