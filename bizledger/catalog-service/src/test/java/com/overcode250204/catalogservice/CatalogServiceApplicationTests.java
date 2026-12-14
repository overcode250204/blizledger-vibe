package com.overcode250204.catalogservice;

import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import com.overcode250204.catalogservice.elasticsearch.ProductSearchRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.cloud.config.fail-fast=false"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@TestPropertySource(properties = "bizledger.gateway.shared-secret=test-only-gateway-shared-secret-minimum-32-bytes")
class CatalogServiceApplicationTests {
    private static final String GATEWAY_SECRET = "test-only-gateway-shared-secret-minimum-32-bytes";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductSearchRepository productSearchRepository;

    @Test
    void contextLoads() {
    }

    @Test
    void rejectsForgedIdentityHeadersWithoutSignedGatewayContext() throws Exception {
        mockMvc.perform(get("/api/v1/products")
                        .header("X-Tenant-Id", UUID.randomUUID().toString())
                        .header("X-Permissions", "product:read"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTenantHeaderThatConflictsWithSignedGatewayContext() throws Exception {
        UUID trustedTenant = UUID.randomUUID();
        GatewayIdentityContext identity = new GatewayIdentityContext(
                UUID.randomUUID().toString(), trustedTenant.toString(), "catalog-test@example.test",
                List.of("USER"), List.of("product:read"), Instant.now().getEpochSecond());

        mockMvc.perform(get("/api/v1/products")
                        .header("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET))
                        .header("X-Tenant-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
    }
}
