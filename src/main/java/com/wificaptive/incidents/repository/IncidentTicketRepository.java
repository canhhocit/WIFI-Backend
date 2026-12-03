package com.wificaptive.incidents.repository;
import java.util.UUID;

import com.wificaptive.incidents.entity.IncidentTicket;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface IncidentTicketRepository extends JpaRepository<IncidentTicket, UUID> {

    Optional<IncidentTicket> findByTicketCode(String ticketCode);

    boolean existsByTicketCode(String ticketCode);

    Page<IncidentTicket> findByStatus(String status, Pageable pageable);

    Page<IncidentTicket> findByLocationIdIn(Collection<UUID> locationIds, Pageable pageable);

    Page<IncidentTicket> findByStatusAndLocationIdIn(String status, Collection<UUID> locationIds, Pageable pageable);

    List<IncidentTicket> findByLocationId(UUID locationId);

    List<IncidentTicket> findByLocationIdAndStatusIn(UUID locationId, List<String> statuses);

    List<IncidentTicket> findByDeviceIdAndStatusIn(UUID deviceId, List<String> statuses);

    List<IncidentTicket> findByStatusInAndLocationIdIsNotNull(Collection<String> statuses);

    long countByStatus(String status);

    @org.springframework.data.jpa.repository.Query("SELECT t.locationId, COUNT(t) FROM IncidentTicket t WHERE t.locationId IS NOT NULL GROUP BY t.locationId")
    List<Object[]> countIncidentsGroupByLocation();

    @org.springframework.data.jpa.repository.Query("SELECT t.locationId, COUNT(t) FROM IncidentTicket t WHERE t.locationId IS NOT NULL AND UPPER(t.status) IN :statuses GROUP BY t.locationId")
    List<Object[]> countIncidentsGroupByLocationAndStatusIn(@org.springframework.data.repository.query.Param("statuses") Collection<String> statuses);

    List<IncidentTicket> findByCreatedAtGreaterThanEqualAndCreatedAtLessThan(Instant start, Instant end);
}

