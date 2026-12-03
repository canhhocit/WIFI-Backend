package com.wificaptive.surveys.repository;
import java.util.UUID;

import com.wificaptive.surveys.entity.SurveyQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SurveyQuestionRepository extends JpaRepository<SurveyQuestion, UUID> {
    List<SurveyQuestion> findBySurveyIdOrderBySortOrderAsc(UUID surveyId);
    void deleteBySurveyId(UUID surveyId);
}

