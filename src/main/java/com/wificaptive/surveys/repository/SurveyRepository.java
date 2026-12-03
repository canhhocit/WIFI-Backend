package com.wificaptive.surveys.repository;
import java.util.UUID;

import com.wificaptive.surveys.entity.Survey;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SurveyRepository extends JpaRepository<Survey, UUID> {
    Page<Survey> findByActive(boolean active, Pageable pageable);
    Optional<Survey> findByCampaignIdAndActiveTrue(UUID campaignId);
    List<Survey> findByCampaignId(UUID campaignId);
    Optional<Survey> findFirstByActiveTrueOrderByCreatedAtDesc();
}

