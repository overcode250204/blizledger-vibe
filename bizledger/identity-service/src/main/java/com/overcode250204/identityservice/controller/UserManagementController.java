package com.overcode250204.identityservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.identityservice.annotation.CurrentUser;
import com.overcode250204.identityservice.dto.user.CreateUserRequest;
import com.overcode250204.identityservice.dto.user.PagedResponse;
import com.overcode250204.identityservice.dto.user.UpdateUserRequest;
import com.overcode250204.identityservice.dto.user.UserResponse;
import com.overcode250204.identityservice.entity.AuthenticatedUser;
import com.overcode250204.identityservice.service.IUserManagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserManagementController {
    private final IUserManagementService userManagementService;

    @GetMapping
    @PreAuthorize("hasAuthority('user:read')")
    public ApiResponse<PagedResponse<UserResponse>> listUsers(
            @CurrentUser AuthenticatedUser actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return ApiResponse.success(userManagementService.listUsers(actor.tenantId(), pageable));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('user:write')")
    public ApiResponse<UserResponse> createUser(@CurrentUser AuthenticatedUser actor,
                                                 @Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.success(userManagementService.createUser(actor.tenantId(), request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('user:write')")
    public ApiResponse<UserResponse> updateUser(@CurrentUser AuthenticatedUser actor,
                                                @PathVariable UUID id,
                                                @Valid @RequestBody UpdateUserRequest request) {
        return ApiResponse.success(userManagementService.updateUser(actor.tenantId(), id, request));
    }

    @PostMapping("/{id}/lock")
    @PreAuthorize("hasAuthority('user:write')")
    public ApiResponse<UserResponse> lockUser(@CurrentUser AuthenticatedUser actor, @PathVariable UUID id) {
        return ApiResponse.success(userManagementService.setLocked(actor.tenantId(), id, true));
    }

    @PostMapping("/{id}/unlock")
    @PreAuthorize("hasAuthority('user:write')")
    public ApiResponse<UserResponse> unlockUser(@CurrentUser AuthenticatedUser actor, @PathVariable UUID id) {
        return ApiResponse.success(userManagementService.setLocked(actor.tenantId(), id, false));
    }
}
