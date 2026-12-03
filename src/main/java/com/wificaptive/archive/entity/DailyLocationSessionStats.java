package com.wificaptive.archive.entity;

import com.wificaptive.sessions.entity.SessionStatus;
import jakarta.persistence.*;
import java.util.UUID;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(
        name = "daily_location_session_stats",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_daily_loc_sess_stats",
                columnNames = {"stat_date", "location_id", "status"}
        )
)
public class DailyLocationSessionStats {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "location_id", nullable = false)
    private UUID locationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SessionStatus status;

    @Column(name = "session_count", nullable = false)
    private Long sessionCount = 0L;

    @Column(name = "total_bytes", nullable = false)
    private Long totalBytes = 0L;

    @Column(name = "archived_at", nullable = false)
    private Instant archivedAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public LocalDate getStatDate() { return statDate; }
    public void setStatDate(LocalDate statDate) { this.statDate = statDate; }

    public UUID getLocationId() { return locationId; }
    public void setLocationId(UUID locationId) { this.locationId = locationId; }

    public SessionStatus getStatus() { return status; }
    public void setStatus(SessionStatus status) { this.status = status; }

    public Long getSessionCount() { return sessionCount; }
    public void setSessionCount(Long sessionCount) { this.sessionCount = sessionCount; }

    public Long getTotalBytes() { return totalBytes; }
    public void setTotalBytes(Long totalBytes) { this.totalBytes = totalBytes; }

    public Instant getArchivedAt() { return archivedAt; }
    public void setArchivedAt(Instant archivedAt) { this.archivedAt = archivedAt; }
}
