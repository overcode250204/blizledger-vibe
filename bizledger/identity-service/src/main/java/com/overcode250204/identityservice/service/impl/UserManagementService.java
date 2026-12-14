package com.overcode250204.identityservice.service.impl;

import com.overcode250204.common.annotation.AuditLog;
import com.overcode250204.common.exception.InvalidStateException;
import com.overcode250204.identityservice.dto.user.CreateUserRequest;
import com.overcode250204.identityservice.dto.user.PagedResponse;
import com.overcode250204.identityservice.dto.user.UpdateUserRequest;
import com.overcode250204.identityservice.dto.user.UserResponse;
import com.overcode250204.identityservice.entity.Role;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.exception.EmailAlreadyExistsException;
import com.overcode250204.identityservice.exception.IdentityErrorCode;
import com.overcode250204.identityservice.exception.RoleNotFoundException;
import com.overcode250204.identityservice.exception.UserNotFoundException;
import com.overcode250204.identityservice.repository.RoleRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IOutboxService;
import com.overcode250204.identityservice.service.IUserManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserManagementService implements IUserManagementService {
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final PasswordEncoder passwordEncoder;
    private final IOutboxService outboxService;
    private final AuthSessionService authSessionService;

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<UserResponse> listUsers(UUID tenantId, Pageable pageable) {
        Page<User> users = userRepository.findByTenantId(tenantId, pageable);
        if (users.isEmpty()) {
            return PagedResponse.from(users.map(user -> toResponse(user, null)));
        }

        List<UUID> userIds = users.getContent().stream().map(User::getId).toList();
        Map<UUID, UUID> roleIds = new HashMap<>();
        userRoleRepository.findRoleIdsByUserIds(userIds).forEach(row ->
                roleIds.putIfAbsent((UUID) row[0], (UUID) row[1]));
        return PagedResponse.from(users.map(user -> toResponse(user, roleIds.get(user.getId()))));
    }

    @Override
    @Transactional
    @AuditLog(action = "USER_CREATED", resource = "user", description = "Tenant user account created")
    public UserResponse createUser(UUID tenantId, CreateUserRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException(email);
        }
        if (request.initialPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidStateException(IdentityErrorCode.PASSWORD_TOO_LONG,
                    "Initial password must be at most 72 UTF-8 bytes");
        }

        Role role = roleRepository.findByIdAndTenantId(request.roleId(), tenantId)
                .orElseThrow(() -> new RoleNotFoundException(request.roleId()));
        User user = new User(UUID.randomUUID(), tenantId, email,
                passwordEncoder.encode(request.initialPassword()), request.fullName().trim(), true,
                OffsetDateTime.now());
        userRepository.save(user);
        userRoleRepository.assignRoleToUser(user.getId(), role.getId());
        publishUserEvent("user.created", user, role.getId());
        return toResponse(user, role.getId());
    }

    @Override
    @Transactional
    @AuditLog(action = "USER_UPDATED", resource = "user", description = "Tenant user account updated")
    public UserResponse updateUser(UUID tenantId, UUID userId, UpdateUserRequest request) {
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        Role role = roleRepository.findByIdAndTenantId(request.roleId(), tenantId)
                .orElseThrow(() -> new RoleNotFoundException(request.roleId()));
        String email = normalizeEmail(request.email());
        if (!email.equalsIgnoreCase(user.getEmail()) && userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException(email);
        }

        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        userRepository.save(user);
        authSessionService.revokeAllForUser(userId);
        userRoleRepository.deleteRolesForUser(userId);
        userRoleRepository.assignRoleToUser(userId, role.getId());
        publishUserEvent("user.updated", user, role.getId());
        return toResponse(user, role.getId());
    }

    @Override
    @Transactional
    @AuditLog(action = "USER_ACCESS_CHANGED", resource = "user", description = "Tenant user lock state changed")
    public UserResponse setLocked(UUID tenantId, UUID userId, boolean locked) {
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        boolean shouldBeActive = !locked;
        if (user.isActive() != shouldBeActive) {
            user.setActive(shouldBeActive);
            userRepository.save(user);
            if (locked) {
                authSessionService.revokeAllForUser(userId);
            }
            outboxService.saveEvent("identity.events", locked ? "user.locked" : "user.unlocked", tenantId,
                    null, Map.of("userId", userId.toString(), "tenantId", tenantId.toString()));
        }
        UUID roleId = userRoleRepository.findRoleIdsByUserIds(List.of(userId)).stream()
                .findFirst().map(row -> (UUID) row[1]).orElse(null);
        return toResponse(user, roleId);
    }

    private void publishUserEvent(String eventType, User user, UUID roleId) {
        outboxService.saveEvent("identity.events", eventType, user.getTenantId(), null,
                Map.of("userId", user.getId().toString(), "tenantId", user.getTenantId().toString(),
                        "email", user.getEmail(), "fullName", user.getFullName(), "roleId", roleId.toString()));
    }

    private static UserResponse toResponse(User user, UUID roleId) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), roleId,
                user.isActive() ? "active" : "locked", user.getLastLoginAt(), user.getCreatedAt());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
