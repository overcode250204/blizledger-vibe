package com.overcode250204.identityservice.service;

import com.overcode250204.identityservice.dto.user.CreateUserRequest;
import com.overcode250204.identityservice.dto.user.PagedResponse;
import com.overcode250204.identityservice.dto.user.UpdateUserRequest;
import com.overcode250204.identityservice.dto.user.UserResponse;
import org.springframework.data.domain.Pageable;
import java.util.UUID;

public interface IUserManagementService {
    PagedResponse<UserResponse> listUsers(UUID tenantId, Pageable pageable);
    UserResponse createUser(UUID tenantId, CreateUserRequest request);
    UserResponse updateUser(UUID tenantId, UUID userId, UpdateUserRequest request);
    UserResponse setLocked(UUID tenantId, UUID userId, boolean locked);
}
