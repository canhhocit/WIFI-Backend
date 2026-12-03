package com.wificaptive.surveys.repository;
import java.util.UUID;

import com.wificaptive.surveys.entity.SurveyBranchingRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SurveyBranchingRuleRepository extends JpaRepository<SurveyBranchingRule, UUID> {
    List<SurveyBranchingRule> findByQuestionId(UUID questionId);
}

