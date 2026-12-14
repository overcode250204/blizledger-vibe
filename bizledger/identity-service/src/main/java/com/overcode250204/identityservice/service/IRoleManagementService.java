package com.overcode250204.identityservice.service;

import com.overcode250204.identityservice.dto.role.CreateRoleRequest;
import com.overcode250204.identityservice.dto.role.RoleResponse;
import com.overcode250204.identityservice.dto.role.UpdateRolePermissionsRequest;
import java.util.List;
import java.util.UUID;

public interface IRoleManagementService {
    List<RoleResponse> listRoles(UUID tenantId);
    RoleResponse createRole(UUID tenantId, CreateRoleRequest request);
    RoleResponse updatePermissions(UUID tenantId, UUID roleId, UpdateRolePermissionsRequest request);
}
