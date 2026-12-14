package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.dto.user.CreateUserRequest;
import com.overcode250204.identityservice.entity.Role;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.exception.RoleNotFoundException;
import com.overcode250204.identityservice.repository.RoleRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IOutboxService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserManagementServiceTest {
    @Mock UserRepository userRepository;
    @Mock RoleRepository roleRepository;
    @Mock UserRoleRepository userRoleRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock IOutboxService outboxService;
    @Mock AuthSessionService authSessionService;
    @InjectMocks UserManagementService service;

    @Test
    void createUserHashesPasswordAssignsTenantRoleAndDoesNotExposeSecret() {
        UUID tenantId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        Role role = new Role(roleId, tenantId, "OPERATIONS", "Operations");
        when(userRepository.existsByEmail("jane@example.test")).thenReturn(false);
        when(roleRepository.findByIdAndTenantId(roleId, tenantId)).thenReturn(Optional.of(role));
        when(passwordEncoder.encode("correct-horse-battery")).thenReturn("$2a$encoded-hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.createUser(tenantId,
                new CreateUserRequest(" Jane Doe ", "Jane@Example.Test", "correct-horse-battery", roleId));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertEquals("jane@example.test", userCaptor.getValue().getEmail());
        assertEquals("$2a$encoded-hash", userCaptor.getValue().getPasswordHash());
        assertEquals("Jane Doe", response.fullName());
        assertEquals("active", response.status());
        assertEquals(roleId, response.roleId());
        verify(userRoleRepository).assignRoleToUser(response.id(), roleId);
        verify(outboxService).saveEvent(eq("identity.events"), eq("user.created"), eq(tenantId), isNull(), anyMap());
    }

    @Test
    void createUserRejectsRoleOutsideActorTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID otherTenantRoleId = UUID.randomUUID();
        when(userRepository.existsByEmail("jane@example.test")).thenReturn(false);
        when(roleRepository.findByIdAndTenantId(otherTenantRoleId, tenantId)).thenReturn(Optional.empty());

        assertThrows(RoleNotFoundException.class, () -> service.createUser(tenantId,
                new CreateUserRequest("Jane Doe", "jane@example.test", "correct-horse-battery", otherTenantRoleId)));
        verify(userRepository, never()).save(any());
        verify(userRoleRepository, never()).assignRoleToUser(any(), any());
        verifyNoInteractions(outboxService);
    }

    @Test
    void lockingUserPersistsInactiveStateAndPublishesOnlyOnTransition() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        User user = new User(userId, tenantId, "jane@example.test", "hash", "Jane Doe", true,
                java.time.OffsetDateTime.now());
        when(userRepository.findByIdAndTenantId(userId, tenantId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRoleRepository.findRoleIdsByUserIds(List.of(userId))).thenReturn(List.of());

        var response = service.setLocked(tenantId, userId, true);

        assertEquals("locked", response.status());
        verify(userRepository).save(user);
        verify(outboxService).saveEvent(eq("identity.events"), eq("user.locked"), eq(tenantId), isNull(), anyMap());
        verify(authSessionService).revokeAllForUser(userId);

        clearInvocations(userRepository, userRoleRepository, outboxService);
        service.setLocked(tenantId, userId, true);
        verify(userRepository, never()).save(any());
        verify(outboxService, never()).saveEvent(any(), any(), any(), any(), any());
    }
}
