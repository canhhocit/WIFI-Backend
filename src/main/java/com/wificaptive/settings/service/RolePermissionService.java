package com.wificaptive.settings.service;

import com.wificaptive.audit.entity.AuditAction;
import com.wificaptive.audit.service.AuditService;
import com.wificaptive.settings.dto.RolePermissionDto;
import com.wificaptive.settings.dto.UpdateRolePermissionRequest;
import com.wificaptive.settings.entity.RolePermission;
import com.wificaptive.settings.repository.RolePermissionRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service("rbac")
public class RolePermissionService {

    private final RolePermissionRepository repository;
    private final AuditService auditService;
    private final Map<String, Optional<RolePermissionDto>> permissionCache = new ConcurrentHashMap<>();
    private volatile List<RolePermissionDto> allPermissionsCache;
    private volatile boolean defaultsEnsured = false;

    public RolePermissionService(RolePermissionRepository repository, AuditService auditService) {
        this.repository = repository;
        this.auditService = auditService;
    }

    @Transactional
    public List<RolePermissionDto> getAllPermissions() {
        ensureDefaultPermissionsIfNeeded();
        List<RolePermissionDto> cached = allPermissionsCache;
        if (cached != null) {
            return cached;
        }
        List<RolePermissionDto> loaded = repository.findAll().stream()
                .map(RolePermissionDto::from)
                .toList();
        allPermissionsCache = loaded;
        return loaded;
    }

    @Transactional
    public List<RolePermissionDto> getPermissionsByRole(String roleName) {
        ensureDefaultPermissionsIfNeeded();
        return repository.findByRoleName(roleName).stream()
                .map(RolePermissionDto::from)
                .toList();
    }

    private void ensureDefaultPermissionsIfNeeded() {
        if (!defaultsEnsured) {
            ensureDefaultPermissions();
        }
    }

    private void invalidateCache() {
        permissionCache.clear();
        allPermissionsCache = null;
    }

    @Transactional
    public void ensureDefaultPermissions() {
        String[] modules = {"LOCATIONS", "DEVICES", "CAMPAIGNS", "INCIDENTS", "USERS", "SETTINGS"};
        String[] roles = {"ROLE_SOTTTT_ADMIN", "ROLE_COMMUNE_OFFICER"};
        boolean repaired = false;

        for (String role : roles) {
            List<RolePermission> rolePerms = repository.findByRoleName(role);
            boolean needsRepair = rolePerms.isEmpty() || rolePerms.stream().noneMatch(RolePermission::isCanView);
            if (needsRepair) {
                repaired = true;
                for (String module : modules) {
                    RolePermission perm = repository.findByRoleNameAndModuleName(role, module)
                            .orElseGet(() -> {
                                RolePermission np = new RolePermission();
                                np.setRoleName(role);
                                np.setModuleName(module);
                                return np;
                            });
                    perm.setCanView(getDefaultPermission(role, module, "VIEW"));
                    perm.setCanCreate(getDefaultPermission(role, module, "CREATE"));
                    perm.setCanEdit(getDefaultPermission(role, module, "EDIT"));
                    perm.setCanDelete(getDefaultPermission(role, module, "DELETE"));
                    perm.setCanApprove(getDefaultPermission(role, module, "APPROVE"));
                    repository.save(perm);
                }
            }
        }
        defaultsEnsured = true;
        if (repaired) {
            invalidateCache();
        }
    }

    @Transactional
    public RolePermissionDto updatePermission(UpdateRolePermissionRequest request, String currentUsername) {
        RolePermission perm = repository.findByRoleNameAndModuleName(request.getRoleName(), request.getModuleName())
                .orElseGet(() -> {
                    RolePermission newPerm = new RolePermission();
                    newPerm.setRoleName(request.getRoleName());
                    newPerm.setModuleName(request.getModuleName());
                    return newPerm;
                });

        perm.setCanView(request.getCanView());
        perm.setCanCreate(request.getCanCreate());
        perm.setCanEdit(request.getCanEdit());
        perm.setCanDelete(request.getCanDelete());
        perm.setCanApprove(request.getCanApprove());

        RolePermission saved = repository.save(perm);
        invalidateCache();

        auditService.recordEvent(
                AuditAction.ROLE_PERMISSION_UPDATE,
                currentUsername,
                "SYSTEM",
                "ROLE_PERMISSION",
                saved.getId() != null ? saved.getId().toString() : "",
                "Cập nhật ma trận phân quyền cho vai trò: " + saved.getRoleName() + " trên phân hệ: " + saved.getModuleName()
        );

        return RolePermissionDto.from(saved);
    }

    @Transactional
    public List<RolePermissionDto> updatePermissionsBatch(List<UpdateRolePermissionRequest> requests, String currentUsername) {
        if (requests == null || requests.isEmpty()) {
            return List.of();
        }
        return requests.stream()
                .map(req -> updatePermission(req, currentUsername))
                .toList();
    }

    public boolean hasPermission(String moduleName, String action) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }

        for (GrantedAuthority authority : auth.getAuthorities()) {
            String role = authority.getAuthority();
            if ("ROLE_SUPER_ADMIN".equals(role) || "ROLE_ADMIN".equals(role)) {
                return true;
            }
        }

        String normalizedAction = action != null ? action.toUpperCase() : "";
        for (GrantedAuthority authority : auth.getAuthorities()) {
            String role = authority.getAuthority();
            if (!role.startsWith("ROLE_")) {
                role = "ROLE_" + role;
            }

            Optional<RolePermissionDto> permOpt = findCachedPermission(role, moduleName);
            if (permOpt.isEmpty()) {
                if ("ROLE_COMMUNE_OFFICER".equals(role)) {
                    permOpt = findCachedPermission("ROLE_DISTRICT_OFFICER", moduleName);
                } else if ("ROLE_DISTRICT_OFFICER".equals(role)) {
                    permOpt = findCachedPermission("ROLE_COMMUNE_OFFICER", moduleName);
                }
            }

            if (permOpt.isPresent()) {
                RolePermissionDto perm = permOpt.get();
                boolean allowed = switch (normalizedAction) {
                    case "VIEW" -> perm.isCanView();
                    case "CREATE" -> perm.isCanCreate();
                    case "EDIT" -> perm.isCanEdit();
                    case "DELETE" -> perm.isCanDelete();
                    case "APPROVE" -> perm.isCanApprove();
                    default -> false;
                };
                if (allowed) {
                    return true;
                }
            } else {
                if (getDefaultPermission(role, moduleName, normalizedAction)) {
                    return true;
                }
            }
        }

        return false;
    }

    private Optional<RolePermissionDto> findCachedPermission(String role, String moduleName) {
        String key = role + "|" + moduleName;
        return permissionCache.computeIfAbsent(key,
                k -> repository.findByRoleNameAndModuleName(role, moduleName).map(RolePermissionDto::from));
    }

    private boolean getDefaultPermission(String role, String moduleName, String action) {
        if ("ROLE_SUPER_ADMIN".equals(role) || "ROLE_ADMIN".equals(role)) {
            return true;
        }
        if ("ROLE_SOTTTT_ADMIN".equals(role)) {
            return switch (moduleName) {
                case "LOCATIONS" -> "VIEW".equals(action) || "CREATE".equals(action) || "EDIT".equals(action) || "APPROVE".equals(action);
                case "DEVICES" -> "VIEW".equals(action);
                case "CAMPAIGNS" -> true;
                case "INCIDENTS" -> "VIEW".equals(action) || "APPROVE".equals(action);
                case "USERS" -> "VIEW".equals(action) || "CREATE".equals(action) || "EDIT".equals(action);
                case "SETTINGS" -> "VIEW".equals(action);
                default -> false;
            };
        }
        if ("ROLE_COMMUNE_OFFICER".equals(role) || "ROLE_DISTRICT_OFFICER".equals(role)) {
            return switch (moduleName) {
                case "LOCATIONS" -> "VIEW".equals(action) || "EDIT".equals(action);
                case "DEVICES" -> "VIEW".equals(action);
                case "CAMPAIGNS" -> "VIEW".equals(action) || "CREATE".equals(action);
                case "INCIDENTS" -> "VIEW".equals(action) || "CREATE".equals(action);
                default -> false;
            };
        }
        return false;
    }
}

