package com.overcode250204.inventoryservice;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@TestPropertySource(properties = "bizledger.gateway.shared-secret=test-only-gateway-shared-secret-minimum-32-bytes")
class InventoryServiceApplicationTests {
    private static final String GATEWAY_SECRET = "test-only-gateway-shared-secret-minimum-32-bytes";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void contextLoads() {
    }

    @Test
    void rejectsForgedIdentityHeadersWithoutSignedGatewayContext() throws Exception {
        mockMvc.perform(get("/api/v1/inventory")
                        .header("X-Tenant-Id", UUID.randomUUID().toString())
                        .header("X-Permissions", "inventory:read"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTenantHeaderThatConflictsWithSignedGatewayContext() throws Exception {
        UUID trustedTenant = UUID.randomUUID();
        GatewayIdentityContext identity = new GatewayIdentityContext(
                UUID.randomUUID().toString(), trustedTenant.toString(), "inventory-test@example.test",
                List.of("USER"), List.of("inventory:read"), Instant.now().getEpochSecond());

        mockMvc.perform(get("/api/v1/inventory")
                        .header("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET))
                        .header("X-Tenant-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
    }
}
