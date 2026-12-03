package com.wificaptive.surveys.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "survey_branching_rules")
public class SurveyBranchingRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "question_id", nullable = false)
    private UUID questionId;

    @Column(name = "condition_value", nullable = false)
    private String conditionValue;

    @Column(name = "next_question_id")
    private UUID nextQuestionId;

    @Column(name = "terminate_survey", nullable = false)
    private boolean terminateSurvey = false;

    public SurveyBranchingRule() {}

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

