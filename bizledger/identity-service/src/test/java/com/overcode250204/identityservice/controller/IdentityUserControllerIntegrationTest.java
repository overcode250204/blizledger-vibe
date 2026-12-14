package com.overcode250204.identityservice.controller;

import com.overcode250204.identityservice.entity.Role;
import com.overcode250204.identityservice.entity.Tenant;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.entity.UserRole;
import com.overcode250204.identityservice.entity.UserRoleId;
import com.overcode250204.common.aspect.AuditLogAspect;
import com.overcode250204.common.aspect.IdempotentInboxAspect;
import com.overcode250204.common.web.GlobalExceptionHandler;
import com.overcode250204.identityservice.repository.RoleRepository;
import com.overcode250204.identityservice.repository.TenantRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IJwtTokenService;
import com.overcode250204.identityservice.testutil.JwtTestKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IdentityUserControllerIntegrationTest {
    @DynamicPropertySource
    static void jwtTestKeys(DynamicPropertyRegistry registry) {
        JwtTestKeys.registerIdentityServiceProperties(registry);
    }

    @Autowired MockMvc mockMvc;
    @Autowired TenantRepository tenantRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired UserRoleRepository userRoleRepository;
    @Autowired IJwtTokenService jwtTokenService;
    @Autowired ApplicationContext applicationContext;

    private UUID tenantId;
    private UUID otherTenantId;
    private UUID ownRoleId;
    private String userEmail;

    @BeforeEach
    void createTenantFixtures() {
        tenantId = UUID.randomUUID();
        otherTenantId = UUID.randomUUID();
        userEmail = "same-tenant-" + UUID.randomUUID() + "@example.test";
        OffsetDateTime now = OffsetDateTime.now();
        tenantRepository.save(new Tenant(tenantId, "Primary", "PRIMARY_" + tenantId, "ACTIVE", now));
        tenantRepository.save(new Tenant(otherTenantId, "Foreign", "FOREIGN_" + otherTenantId, "ACTIVE", now));

        Role ownRole = roleRepository.save(new Role(UUID.randomUUID(), tenantId, "OWNER", "Owner"));
        ownRoleId = ownRole.getId();
        Role foreignRole = roleRepository.save(new Role(UUID.randomUUID(), otherTenantId, "OWNER", "Owner"));
        User ownUser = userRepository.save(new User(UUID.randomUUID(), tenantId, userEmail, "hash", "Own user", true, now));
        User foreignUser = userRepository.save(new User(UUID.randomUUID(), otherTenantId,
                "foreign-" + UUID.randomUUID() + "@example.test", "hash", "Foreign user", true, now));
        userRoleRepository.save(new UserRole(new UserRoleId(ownUser.getId(), ownRole.getId())));
        userRoleRepository.save(new UserRole(new UserRoleId(foreignUser.getId(), foreignRole.getId())));
    }

    @Test
    void userListUsesAuthenticatedTenantRatherThanCallerSuppliedTenantHeader() throws Exception {
        String token = jwtTokenService.generateAccessToken(UUID.randomUUID(), tenantId, "owner@example.test",
                List.of("OWNER"), List.of("user:read"));

        mockMvc.perform(get("/api/v1/users?page=0&size=20")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", otherTenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].email").value(userEmail));
    }

    @Test
    void userListRequiresReadPermission() throws Exception {
        String token = jwtTokenService.generateAccessToken(UUID.randomUUID(), tenantId, "owner@example.test",
                List.of("OWNER"), List.of());

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void changingRolePermissionsRequiresDedicatedPermission() throws Exception {
        String token = jwtTokenService.generateAccessToken(UUID.randomUUID(), tenantId, "role-manager@example.test",
                List.of("ROLE_MANAGER"), List.of("role:write"));

        mockMvc.perform(put("/api/v1/roles/{id}/permissions", ownRoleId)
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("{\"permissions\":[]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void sharedExceptionAdviceAndAspectsAreDiscoveredFromCommonModule() {
        org.junit.jupiter.api.Assertions.assertNotNull(applicationContext.getBean(GlobalExceptionHandler.class));
        org.junit.jupiter.api.Assertions.assertNotNull(applicationContext.getBean(AuditLogAspect.class));
        org.junit.jupiter.api.Assertions.assertNotNull(applicationContext.getBean(IdempotentInboxAspect.class));
    }
}
