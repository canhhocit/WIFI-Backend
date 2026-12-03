package com.wificaptive.settings.repository;
import java.util.UUID;

import com.wificaptive.settings.entity.RolePermission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RolePermissionRepository extends JpaRepository<RolePermission, UUID> {
    List<RolePermission> findByRoleName(String roleName);
    Optional<RolePermission> findByRoleNameAndModuleName(String roleName, String moduleName);
}

