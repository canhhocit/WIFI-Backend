package com.wificaptive.incidents.repository;
import java.util.UUID;

import com.wificaptive.incidents.entity.CitizenIssueReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface CitizenIssueReportRepository extends JpaRepository<CitizenIssueReport, UUID> {

    long countByLocationIdAndCreatedAtAfterAndIncidentTicketIdIsNull(UUID locationId, Instant cutoff);

    List<CitizenIssueReport> findByLocationIdAndCreatedAtAfterAndIncidentTicketIdIsNullOrderByCreatedAtAsc(UUID locationId, Instant cutoff);

    Page<CitizenIssueReport> findByLocationIdOrderByCreatedAtDesc(UUID locationId, Pageable pageable);

    Page<CitizenIssueReport> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    Page<CitizenIssueReport> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<CitizenIssueReport> findByIncidentTicketId(UUID incidentTicketId);
}
