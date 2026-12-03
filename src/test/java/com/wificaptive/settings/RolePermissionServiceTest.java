package com.wificaptive.settings;

import java.util.UUID;

import com.wificaptive.audit.service.AuditService;
import com.wificaptive.settings.dto.UpdateRolePermissionRequest;
import com.wificaptive.settings.entity.RolePermission;
import com.wificaptive.settings.repository.RolePermissionRepository;
import com.wificaptive.settings.service.RolePermissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RolePermissionServiceTest {

    @Mock
    private RolePermissionRepository repository;

    @Mock
    private AuditService auditService;

    private RolePermissionService service;

    @BeforeEach
    void setUp() {
        service = new RolePermissionService(repository, auditService);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "commune1",
                        "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_COMMUNE_OFFICER"))
                )
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void hasPermissionCachesDatabaseLookupAndInvalidatesOnUpdate() {
        RolePermission viewOnly = new RolePermission("ROLE_COMMUNE_OFFICER", "DEVICES", true, false, false, false, false);
        viewOnly.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        when(repository.findByRoleNameAndModuleName("ROLE_COMMUNE_OFFICER", "DEVICES"))
                .thenReturn(Optional.of(viewOnly));

        assertTrue(service.hasPermission("DEVICES", "VIEW"));
        assertFalse(service.hasPermission("DEVICES", "EDIT"));
        // Cả 2 lần check cùng role+module chỉ query DB đúng 1 lần
        verify(repository, times(1)).findByRoleNameAndModuleName("ROLE_COMMUNE_OFFICER", "DEVICES");

        RolePermission updated = new RolePermission("ROLE_COMMUNE_OFFICER", "DEVICES", true, false, true, false, false);
        updated.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        when(repository.save(any(RolePermission.class))).thenReturn(updated);

        UpdateRolePermissionRequest req = new UpdateRolePermissionRequest();
        req.setRoleName("ROLE_COMMUNE_OFFICER");
        req.setModuleName("DEVICES");
        req.setCanView(true);
        req.setCanCreate(false);
        req.setCanEdit(true);
        req.setCanDelete(false);
        req.setCanApprove(false);

        service.updatePermission(req, "superadmin");

        // Sau update, cache bị xóa và quyền mới có hiệu lực ngay
        when(repository.findByRoleNameAndModuleName("ROLE_COMMUNE_OFFICER", "DEVICES"))
                .thenReturn(Optional.of(updated));
        assertTrue(service.hasPermission("DEVICES", "EDIT"));
        verify(repository, times(3)).findByRoleNameAndModuleName("ROLE_COMMUNE_OFFICER", "DEVICES");
    }
}
