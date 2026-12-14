package com.overcode250204.paymentservice;

import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.ActiveProfiles;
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
class PaymentServiceApplicationTests {

    private static final String GATEWAY_SECRET = "test-only-gateway-shared-secret-minimum-32-bytes";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void contextLoads() {
    }

    @Test
    void directRequestWithForgedTenantHeaderIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/payments")
                        .header("X-Tenant-Id", UUID.randomUUID().toString())
                        .header("X-Roles", "ADMIN")
                        .header("X-Permissions", "payment:read"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void conflictingTenantHeaderCannotOverrideSignedGatewayIdentity() throws Exception {
        UUID trustedTenant = UUID.randomUUID();
        GatewayIdentityContext identity = identity(trustedTenant);

        mockMvc.perform(get("/api/v1/payments")
                        .header("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET))
                        .header("X-Tenant-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void acceptsMatchingSignedGatewayIdentityForAuthorizedRead() throws Exception {
        UUID trustedTenant = UUID.randomUUID();
        GatewayIdentityContext identity = identity(trustedTenant);

        mockMvc.perform(get("/api/v1/payments")
                        .header("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET))
                        .header("X-Tenant-Id", trustedTenant.toString()))
                .andExpect(status().isOk());
    }

    private static GatewayIdentityContext identity(UUID tenantId) {
        return new GatewayIdentityContext(
                UUID.randomUUID().toString(),
                tenantId.toString(),
                "payment-test@example.test",
                List.of("USER"),
                List.of("payment:read"),
                Instant.now().getEpochSecond());
    }

}
