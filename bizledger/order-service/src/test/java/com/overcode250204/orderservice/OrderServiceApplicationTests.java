package com.overcode250204.orderservice;

import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@TestPropertySource(properties = "bizledger.gateway.shared-secret=test-only-gateway-shared-secret-minimum-32-bytes")
class OrderServiceApplicationTests {
    private static final String GATEWAY_SECRET = "test-only-gateway-shared-secret-minimum-32-bytes";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void contextLoads() {
    }

    @Test
    void rejectsForgedIdentityHeadersWithoutSignedGatewayContext() throws Exception {
        mockMvc.perform(get("/api/v1/orders")
                        .header("X-Tenant-Id", UUID.randomUUID().toString())
                        .header("X-Permissions", "order:read"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTenantHeaderThatConflictsWithSignedGatewayContext() throws Exception {
        UUID trustedTenant = UUID.randomUUID();
        GatewayIdentityContext identity = new GatewayIdentityContext(
                UUID.randomUUID().toString(), trustedTenant.toString(), "order-test@example.test",
                List.of("USER"), List.of("order:read"), Instant.now().getEpochSecond());

        mockMvc.perform(get("/api/v1/orders")
                        .header("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET))
                        .header("X-Tenant-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void approvalRequiresManagerDirectorOrOwnerRoleAndApprovalPermission() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/orders/{id}/approve", orderId)
                        .header("X-BizLedger-Identity", signedIdentity(tenantId, List.of("USER"),
                                List.of("order:approve")))
                        .header("X-Tenant-Id", tenantId.toString()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/{id}/approve", orderId)
                        .header("X-BizLedger-Identity", signedIdentity(tenantId, List.of("MANAGER"), List.of()))
                        .header("X-Tenant-Id", tenantId.toString()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/{id}/approve", orderId)
                        .header("X-BizLedger-Identity", signedIdentity(tenantId, List.of("MANAGER"),
                                List.of("order:approve")))
                        .header("X-Tenant-Id", tenantId.toString()))
                .andExpect(status().isNotFound());
    }

    private static String signedIdentity(UUID tenantId, List<String> roles, List<String> permissions) {
        GatewayIdentityContext identity = new GatewayIdentityContext(
                UUID.randomUUID().toString(), tenantId.toString(), "order-test@example.test",
                roles, permissions, Instant.now().getEpochSecond());
        return GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET);
    }
}
