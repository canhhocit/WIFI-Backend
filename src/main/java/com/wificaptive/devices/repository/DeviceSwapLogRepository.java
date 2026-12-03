package com.wificaptive.devices.repository;
import java.util.UUID;

import com.wificaptive.devices.entity.DeviceSwapLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DeviceSwapLogRepository extends JpaRepository<DeviceSwapLog, UUID> {
    List<DeviceSwapLog> findByLocationIdOrderBySwappedAtDesc(UUID locationId);
    Page<DeviceSwapLog> findAllByOrderBySwappedAtDesc(Pageable pageable);
}

