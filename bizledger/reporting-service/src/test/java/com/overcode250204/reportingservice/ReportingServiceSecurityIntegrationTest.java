package com.overcode250204.reportingservice;

import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "bizledger.gateway.shared-secret=test-only-gateway-shared-secret-minimum-32-bytes",
        "spring.kafka.listener.auto-startup=false"
})
class ReportingServiceSecurityIntegrationTest {
    private static final String GATEWAY_SECRET = "test-only-gateway-shared-secret-minimum-32-bytes";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void rejectsForgedIdentityHeadersWithoutSignedGatewayContext() throws Exception {
        mockMvc.perform(get("/api/v1/reports/dashboard")
                        .header("X-Tenant-Id", UUID.randomUUID().toString())
                        .header("X-Permissions", "reports:read"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTenantHeaderThatConflictsWithSignedGatewayContext() throws Exception {
        UUID trustedTenant = UUID.randomUUID();
        GatewayIdentityContext identity = new GatewayIdentityContext(
                UUID.randomUUID().toString(), trustedTenant.toString(), "reporting-test@example.test",
                List.of("USER"), List.of("reports:read"), Instant.now().getEpochSecond());

        mockMvc.perform(get("/api/v1/reports/dashboard")
                        .header("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET))
                        .header("X-Tenant-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
    }
}
