package com.wificaptive.surveys.dto;
import java.util.UUID;

import com.wificaptive.surveys.entity.SurveyBranchingRule;

public class SurveyBranchingRuleDto {
    private UUID id;
    private UUID questionId;
    private String conditionValue;
    private UUID nextQuestionId;
    private boolean terminateSurvey;

    public static SurveyBranchingRuleDto from(SurveyBranchingRule r) {
        SurveyBranchingRuleDto dto = new SurveyBranchingRuleDto();
        dto.setId(r.getId());
        dto.setQuestionId(r.getQuestionId());
        dto.setConditionValue(r.getConditionValue());
        dto.setNextQuestionId(r.getNextQuestionId());
        dto.setTerminateSurvey(r.isTerminateSurvey());
        return dto;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getQuestionId() { return questionId; }
    public void setQuestionId(UUID questionId) { this.questionId = questionId; }
    public String getConditionValue() { return conditionValue; }
    public void setConditionValue(String conditionValue) { this.conditionValue = conditionValue; }
    public UUID getNextQuestionId() { return nextQuestionId; }
    public void setNextQuestionId(UUID nextQuestionId) { this.nextQuestionId = nextQuestionId; }
    public boolean isTerminateSurvey() { return terminateSurvey; }
    public void setTerminateSurvey(boolean terminateSurvey) { this.terminateSurvey = terminateSurvey; }
}

