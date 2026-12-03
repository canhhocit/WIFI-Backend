package com.wificaptive.archive.repository;
import java.util.UUID;

import com.wificaptive.archive.entity.LogArchiveBatch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface LogArchiveBatchRepository extends JpaRepository<LogArchiveBatch, UUID> {

    @Query("SELECT b FROM LogArchiveBatch b WHERE " +
           "(:archiveType IS NULL OR b.archiveType = :archiveType) AND " +
           "(:status IS NULL OR b.status = :status) " +
           "ORDER BY b.createdAt DESC")
    Page<LogArchiveBatch> searchBatches(
            @Param("archiveType") String archiveType,
            @Param("status") String status,
            Pageable pageable
    );

    List<LogArchiveBatch> findByStatusAndRetainedUntilBefore(String status, Instant cutoff);
}
