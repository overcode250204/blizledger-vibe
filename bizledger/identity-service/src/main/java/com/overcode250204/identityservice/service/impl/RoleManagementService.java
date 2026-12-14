package com.overcode250204.identityservice.service.impl;

import com.overcode250204.common.annotation.AuditLog;
import com.overcode250204.common.exception.ForbiddenOperationException;
import com.overcode250204.common.exception.InvalidStateException;
import com.overcode250204.common.exception.ResourceNotFoundException;
import com.overcode250204.identityservice.dto.role.CreateRoleRequest;
import com.overcode250204.identityservice.dto.role.RoleResponse;
import com.overcode250204.identityservice.dto.role.UpdateRolePermissionsRequest;
import com.overcode250204.identityservice.entity.Permission;
import com.overcode250204.identityservice.entity.Role;
import com.overcode250204.identityservice.exception.DuplicateRoleException;
import com.overcode250204.identityservice.exception.IdentityErrorCode;
import com.overcode250204.identityservice.exception.RoleNotFoundException;
import com.overcode250204.identityservice.repository.PermissionRepository;
import com.overcode250204.identityservice.repository.RoleRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IOutboxService;
import com.overcode250204.identityservice.service.IRoleManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RoleManagementService implements IRoleManagementService {
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRoleRepository userRoleRepository;
    private final IOutboxService outboxService;
    private final AuthSessionService authSessionService;

    @Override
    @Transactional(readOnly = true)
    public List<RoleResponse> listRoles(UUID tenantId) {
        List<Role> roles = roleRepository.findByTenantIdOrderByNameAsc(tenantId);
        if (roles.isEmpty()) return List.of();

        List<UUID> roleIds = roles.stream().map(Role::getId).toList();
        Map<UUID, List<String>> permissionCodes = new HashMap<>();
        userRoleRepository.findPermissionCodesByRoleIds(roleIds).forEach(row ->
                permissionCodes.computeIfAbsent((UUID) row[0], ignored -> new ArrayList<>()).add((String) row[1]));
        return roles.stream().map(role -> toResponse(role,
                permissionCodes.getOrDefault(role.getId(), List.of()))).toList();
    }

    @Override
    @Transactional
    @AuditLog(action = "ROLE_CREATED", resource = "role", description = "Tenant security role created")
    public RoleResponse createRole(UUID tenantId, CreateRoleRequest request) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (roleRepository.findByTenantIdAndCode(tenantId, code).isPresent()) {
            throw new DuplicateRoleException(code);
        }
        Role role = roleRepository.save(new Role(UUID.randomUUID(), tenantId, code, request.name().trim()));
        outboxService.saveEvent("identity.events", "role.created", tenantId, null,
                Map.of("roleId", role.getId().toString(), "tenantId", tenantId.toString(),
                        "code", role.getCode(), "name", role.getName()));
        return toResponse(role, List.of());
    }

    @Override
    @Transactional
    @AuditLog(action = "ROLE_PERMISSIONS_UPDATED", resource = "role", description = "Tenant role permission mapping updated")
    public RoleResponse updatePermissions(UUID tenantId, UUID roleId, UpdateRolePermissionsRequest request) {
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new RoleNotFoundException(roleId));
        if ("OWNER".equalsIgnoreCase(role.getCode())) {
            throw new ForbiddenOperationException(IdentityErrorCode.ROLE_IMMUTABLE,
                    "The built-in OWNER role cannot be modified");
        }

        List<String> requestedCodes = request.permissions().stream().map(String::trim).distinct().toList();
        if (requestedCodes.size() != request.permissions().size()) {
            throw new InvalidStateException(IdentityErrorCode.PERMISSION_NOT_FOUND,
                    "Permission codes must not contain duplicates");
        }
        List<Permission> permissions = requestedCodes.isEmpty()
                ? List.of() : permissionRepository.findAllByCodeIn(requestedCodes);
        if (permissions.size() != requestedCodes.size()) {
            List<String> foundCodes = permissions.stream().map(Permission::getCode).toList();
            List<String> unknownCodes = requestedCodes.stream().filter(code -> !foundCodes.contains(code)).toList();
            throw new ResourceNotFoundException(IdentityErrorCode.PERMISSION_NOT_FOUND,
                    "Unknown permission codes: " + String.join(", ", unknownCodes));
        }

        userRoleRepository.deletePermissionsForRole(roleId);
        permissions.forEach(permission -> userRoleRepository.assignPermissionToRole(roleId, permission.getId()));
        userRoleRepository.findUserIdsByRoleId(roleId).forEach(authSessionService::revokeAllForUser);
        outboxService.saveEvent("identity.events", "role.permissions.updated", tenantId, null,
                Map.of("roleId", roleId.toString(), "tenantId", tenantId.toString(),
                        "permissions", List.copyOf(requestedCodes)));
        return toResponse(role, requestedCodes);
    }

    private static RoleResponse toResponse(Role role, List<String> permissions) {
        return new RoleResponse(role.getId(), role.getCode(), role.getName(), "", List.copyOf(permissions),
                "OWNER".equalsIgnoreCase(role.getCode()));
    }
}
