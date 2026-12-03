package com.wificaptive.verification.repository;
import java.util.UUID;

import com.wificaptive.verification.entity.RememberedDevice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface RememberedDeviceRepository extends JpaRepository<RememberedDevice, UUID> {
    Optional<RememberedDevice> findByClientMac(String clientMac);

    long countByBypassOtpUntilBefore(Instant cutoff);

    @Modifying
    @Transactional
    @Query("DELETE FROM RememberedDevice r WHERE r.bypassOtpUntil < :cutoff")
    int deleteByBypassOtpUntilBefore(@Param("cutoff") Instant cutoff);
}

