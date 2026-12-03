package com.wificaptive.audit.repository;
import java.util.UUID;

import com.wificaptive.audit.entity.AuditAction;
import com.wificaptive.audit.entity.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

@Repository
public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {
    Page<AuditEvent> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<AuditEvent> findByActionOrderByCreatedAtDesc(AuditAction action, Pageable pageable);

    long countByCreatedAtBefore(Instant cutoff);

    @Query("SELECT a FROM AuditEvent a WHERE a.createdAt < :cutoff AND a.createdAt > :lastCreatedAt ORDER BY a.createdAt ASC")
    List<AuditEvent> findArchiveChunk(@Param("cutoff") Instant cutoff, @Param("lastCreatedAt") Instant lastCreatedAt, Pageable pageable);

    @Modifying
    @Transactional
    @Query("DELETE FROM AuditEvent a WHERE a.id IN :ids")
    int deleteByIds(@Param("ids") Collection<UUID> ids);
}
