package com.wificaptive.archive.repository;
import java.util.UUID;

import com.wificaptive.archive.entity.DailyLocationSessionStats;
import com.wificaptive.sessions.entity.SessionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface DailyLocationSessionStatsRepository extends JpaRepository<DailyLocationSessionStats, UUID> {

    Optional<DailyLocationSessionStats> findByStatDateAndLocationIdAndStatus(
            LocalDate statDate, UUID locationId, SessionStatus status
    );

    @Query("SELECT COALESCE(SUM(d.sessionCount), 0) FROM DailyLocationSessionStats d WHERE d.statDate >= :startDate AND d.statDate <= :endDate")
    Long sumSessionsBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("SELECT COALESCE(SUM(d.totalBytes), 0) FROM DailyLocationSessionStats d WHERE d.statDate >= :startDate AND d.statDate <= :endDate")
    Long sumBytesBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("SELECT d.locationId, COALESCE(SUM(d.sessionCount), 0), COALESCE(SUM(d.totalBytes), 0) " +
           "FROM DailyLocationSessionStats d WHERE d.statDate >= :startDate AND d.statDate <= :endDate GROUP BY d.locationId")
    List<Object[]> sumStatsByLocationBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("SELECT COALESCE(SUM(d.sessionCount), 0) FROM DailyLocationSessionStats d")
    Long sumAllSessions();

    @Query("SELECT d.status, COALESCE(SUM(d.sessionCount), 0) FROM DailyLocationSessionStats d GROUP BY d.status")
    List<Object[]> sumSessionsByStatusGroup();

    @Query("SELECT l.name, COALESCE(SUM(d.sessionCount), 0) " +
           "FROM DailyLocationSessionStats d JOIN WifiLocation l ON l.id = d.locationId GROUP BY l.name")
    List<Object[]> sumSessionsGroupByLocationName();

    @Query("SELECT COALESCE(SUM(d.sessionCount), 0) FROM DailyLocationSessionStats d WHERE d.status <> com.wificaptive.sessions.entity.SessionStatus.PENDING")
    Long sumSessionsNotPending();

    @Query("SELECT COALESCE(SUM(d.sessionCount), 0) FROM DailyLocationSessionStats d WHERE d.status IN (" +
           "com.wificaptive.sessions.entity.SessionStatus.AUTHORIZED, " +
           "com.wificaptive.sessions.entity.SessionStatus.EXPIRED, " +
           "com.wificaptive.sessions.entity.SessionStatus.REVOKED, " +
           "com.wificaptive.sessions.entity.SessionStatus.FAILED)")
    Long sumSessionsWithOtp();

    @Query("SELECT COALESCE(SUM(d.sessionCount), 0) FROM DailyLocationSessionStats d WHERE d.status IN (" +
           "com.wificaptive.sessions.entity.SessionStatus.AUTHORIZED, " +
           "com.wificaptive.sessions.entity.SessionStatus.EXPIRED, " +
           "com.wificaptive.sessions.entity.SessionStatus.REVOKED)")
    Long sumSessionsAuthenticated();
}
