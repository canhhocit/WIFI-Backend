package com.wificaptive.gateway.repository;

import com.wificaptive.gateway.entity.GatewayTransaction;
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
public interface GatewayTransactionRepository extends JpaRepository<GatewayTransaction, Long> {
    Page<GatewayTransaction> findAllByOrderByCreatedAtDesc(Pageable pageable);
    List<GatewayTransaction> findBySessionIdOrderByCreatedAtDesc(Long sessionId);
    long countByOperation(String operation);
    long countBySuccessFalse();

    long countByCreatedAtBefore(Instant cutoff);

    @Query("SELECT t FROM GatewayTransaction t WHERE t.createdAt < :cutoff AND t.id > :lastId ORDER BY t.id ASC")
    List<GatewayTransaction> findArchiveChunk(@Param("cutoff") Instant cutoff, @Param("lastId") Long lastId, Pageable pageable);

    @Modifying
    @Transactional
    @Query("DELETE FROM GatewayTransaction t WHERE t.id IN :ids")
    int deleteByIds(@Param("ids") Collection<Long> ids);

    @Modifying
    @Transactional
    @Query("UPDATE GatewayTransaction t SET t.sessionId = NULL WHERE t.sessionId IN :sessionIds")
    int clearSessionReferences(@Param("sessionIds") Collection<Long> sessionIds);
}
