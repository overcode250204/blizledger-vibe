package com.overcode250204.identityservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.identityservice.annotation.CurrentUser;
import com.overcode250204.identityservice.dto.role.CreateRoleRequest;
import com.overcode250204.identityservice.dto.role.RoleResponse;
import com.overcode250204.identityservice.dto.role.UpdateRolePermissionsRequest;
import com.overcode250204.identityservice.entity.AuthenticatedUser;
import com.overcode250204.identityservice.service.IRoleManagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/roles")
@RequiredArgsConstructor
public class RoleManagementController {
    private final IRoleManagementService roleManagementService;

    @GetMapping
    @PreAuthorize("hasAuthority('role:read')")
    public ApiResponse<List<RoleResponse>> listRoles(@CurrentUser AuthenticatedUser actor) {
        return ApiResponse.success(roleManagementService.listRoles(actor.tenantId()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('role:write')")
    public ApiResponse<RoleResponse> createRole(@CurrentUser AuthenticatedUser actor,
                                                 @Valid @RequestBody CreateRoleRequest request) {
        return ApiResponse.success(roleManagementService.createRole(actor.tenantId(), request));
    }

    @PutMapping("/{id}/permissions")
    @PreAuthorize("hasAuthority('role:permissions:write')")
    public ApiResponse<RoleResponse> updatePermissions(@CurrentUser AuthenticatedUser actor,
                                                        @PathVariable UUID id,
                                                        @Valid @RequestBody UpdateRolePermissionsRequest request) {
        return ApiResponse.success(roleManagementService.updatePermissions(actor.tenantId(), id, request));
    }
}
