package com.wificaptive.incidents.repository;
import java.util.UUID;

import com.wificaptive.incidents.entity.IncidentUpdate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface IncidentUpdateRepository extends JpaRepository<IncidentUpdate, UUID> {
    List<IncidentUpdate> findByTicketIdOrderByCreatedAtAsc(UUID ticketId);
}

