package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.dto.role.UpdateRolePermissionsRequest;
import com.overcode250204.identityservice.entity.Permission;
import com.overcode250204.identityservice.entity.Role;
import com.overcode250204.identityservice.exception.RoleNotFoundException;
import com.overcode250204.identityservice.repository.PermissionRepository;
import com.overcode250204.identityservice.repository.RoleRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IOutboxService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoleManagementServiceTest {
    @Mock RoleRepository roleRepository;
    @Mock PermissionRepository permissionRepository;
    @Mock UserRoleRepository userRoleRepository;
    @Mock IOutboxService outboxService;
    @Mock AuthSessionService authSessionService;
    @InjectMocks RoleManagementService service;

    @Test
    void replacesPermissionMappingOnlyWithKnownCodesInTheSameTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        UUID permissionId = UUID.randomUUID();
        Role role = new Role(roleId, tenantId, "FINANCE", "Finance");
        Permission permission = new Permission(permissionId, "order:approve", "Approve orders");
        when(roleRepository.findByIdAndTenantId(roleId, tenantId)).thenReturn(Optional.of(role));
        when(permissionRepository.findAllByCodeIn(List.of("order:approve"))).thenReturn(List.of(permission));
        UUID assignedUserId = UUID.randomUUID();
        when(userRoleRepository.findUserIdsByRoleId(roleId)).thenReturn(List.of(assignedUserId));

        var response = service.updatePermissions(tenantId, roleId,
                new UpdateRolePermissionsRequest(List.of("order:approve")));

        assertEquals(List.of("order:approve"), response.permissions());
        verify(userRoleRepository).deletePermissionsForRole(roleId);
        verify(userRoleRepository).assignPermissionToRole(roleId, permissionId);
        verify(authSessionService).revokeAllForUser(assignedUserId);
        verify(outboxService).saveEvent(eq("identity.events"), eq("role.permissions.updated"), eq(tenantId), isNull(), anyMap());
    }

    @Test
    void refusesChangesToBuiltInOwnerRole() {
        UUID tenantId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        when(roleRepository.findByIdAndTenantId(roleId, tenantId))
                .thenReturn(Optional.of(new Role(roleId, tenantId, "OWNER", "Owner")));

        assertThrows(com.overcode250204.common.exception.ForbiddenOperationException.class,
                () -> service.updatePermissions(tenantId, roleId, new UpdateRolePermissionsRequest(List.of())));
        verifyNoInteractions(permissionRepository, outboxService);
        verify(userRoleRepository, never()).deletePermissionsForRole(any());
    }

    @Test
    void rejectsRoleLookupOutsideCurrentTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        when(roleRepository.findByIdAndTenantId(roleId, tenantId)).thenReturn(Optional.empty());

        assertThrows(RoleNotFoundException.class,
                () -> service.updatePermissions(tenantId, roleId,
                        new UpdateRolePermissionsRequest(List.of("order:approve"))));
        verifyNoInteractions(permissionRepository, userRoleRepository, outboxService);
    }
}
