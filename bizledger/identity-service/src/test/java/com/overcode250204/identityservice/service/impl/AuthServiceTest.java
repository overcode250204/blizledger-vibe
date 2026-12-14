package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.dto.auth.RegisterTenantRequest;
import com.overcode250204.identityservice.entity.Permission;
import com.overcode250204.identityservice.entity.Role;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.repository.PermissionRepository;
import com.overcode250204.identityservice.repository.RoleRepository;
import com.overcode250204.identityservice.repository.TenantRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IOutboxService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    @Test
    void registrationMapsOwnerPermissionsToRoleUsingPersistedPermissionCodes() {
        AuthSessionService authSessionService = mock(AuthSessionService.class);
        IOutboxService outboxService = mock(IOutboxService.class);
        UserRepository userRepository = mock(UserRepository.class);
        UserRoleRepository userRoleRepository = mock(UserRoleRepository.class);
        TenantRepository tenantRepository = mock(TenantRepository.class);
        RoleRepository roleRepository = mock(RoleRepository.class);
        PermissionRepository permissionRepository = mock(PermissionRepository.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        AuthService service = new AuthService(authSessionService, outboxService, userRepository, userRoleRepository,
                tenantRepository, roleRepository, permissionRepository, passwordEncoder);

        when(tenantRepository.existsByCode("ACME")).thenReturn(false);
        when(userRepository.existsByEmail("owner@acme.example")).thenReturn(false);
        when(passwordEncoder.encode("a-secure-owner-password")).thenReturn("encoded-password");
        when(roleRepository.save(any(Role.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(permissionRepository.findByCode(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.save(any(Permission.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(authSessionService.createSessionResponse(any(User.class), anyList(), anyList()))
                .thenAnswer(invocation -> {
                    User user = invocation.getArgument(0);
                    return new com.overcode250204.identityservice.dto.auth.AuthResponse("signed-token", "Bearer",
                            user.getId(), user.getTenantId(), user.getEmail(), user.getFullName(),
                            invocation.getArgument(1), invocation.getArgument(2), "opaque-refresh-token");
                });

        var response = service.registerTenant(new RegisterTenantRequest("Acme", "ACME",
                "owner@acme.example", "a-secure-owner-password", "Acme Owner"));

        var roleCaptor = org.mockito.ArgumentCaptor.forClass(Role.class);
        var userCaptor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(roleRepository).save(roleCaptor.capture());
        verify(userRepository).save(userCaptor.capture());
        Role ownerRole = roleCaptor.getValue();
        UUID ownerUserId = userCaptor.getValue().getId();

        assertEquals("signed-token", response.accessToken());
        assertTrue(response.permissions().contains("user:write"));
        assertTrue(response.permissions().contains("order:approve"));
        verify(userRoleRepository).assignRoleToUser(ownerUserId, ownerRole.getId());
        verify(userRoleRepository, times(response.permissions().size()))
                .assignPermissionToRole(eq(ownerRole.getId()), any(UUID.class));
        verify(userRoleRepository, never()).assignPermissionToRole(eq(ownerUserId), any(UUID.class));
    }
}
