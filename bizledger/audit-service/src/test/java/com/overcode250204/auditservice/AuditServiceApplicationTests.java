package com.overcode250204.auditservice;

import com.overcode250204.auditservice.repository.AuditEventRepository;
import com.overcode250204.auditservice.repository.AuditSearchRepository;
import com.overcode250204.auditservice.entity.AuditEvent;
import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@TestPropertySource(properties = "bizledger.gateway.shared-secret=test-only-gateway-shared-secret-minimum-32-bytes")
class AuditServiceApplicationTests {
    private static final String GATEWAY_SECRET = "test-only-gateway-shared-secret-minimum-32-bytes";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    AuditEventRepository auditEventRepository;

    @MockitoBean
    AuditSearchRepository auditSearchRepository;

    @MockitoBean
    ElasticsearchOperations elasticsearchOperations;

    @Test
    void contextLoads() {
    }

    @Test
    void rejectsForgedIdentityHeadersWithoutSignedGatewayContext() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("X-Tenant-Id", UUID.randomUUID().toString())
                        .header("X-Permissions", "audit:read"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTenantHeaderThatConflictsWithSignedGatewayContext() throws Exception {
        UUID trustedTenant = UUID.randomUUID();
        GatewayIdentityContext identity = new GatewayIdentityContext(
                UUID.randomUUID().toString(), trustedTenant.toString(), "audit-test@example.test",
                List.of("USER"), List.of("audit:read"), Instant.now().getEpochSecond());

        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET))
                        .header("X-Tenant-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void streamsTenantAuditEventsAsNdjson() throws Exception {
        UUID tenantId = UUID.randomUUID();
        AuditEvent event = AuditEvent.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .eventType("order.created")
                .serviceName("order-service")
                .build();
        AuditEvent nextPageEvent = AuditEvent.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .eventType("payment.completed")
                .serviceName("payment-service")
                .build();
        var firstPage = PageRequest.of(0, 500);
        var secondPage = PageRequest.of(1, 500);
        when(auditEventRepository.findByTenantIdOrderByTimestampAsc(eq(tenantId), any()))
                .thenReturn(new SliceImpl<>(List.of(event), firstPage, true))
                .thenReturn(new SliceImpl<>(List.of(nextPageEvent), secondPage, false));
        GatewayIdentityContext identity = new GatewayIdentityContext(
                UUID.randomUUID().toString(), tenantId.toString(), "auditor@example.test",
                List.of("AUDITOR"), List.of("audit:read"), Instant.now().getEpochSecond());

        MvcResult pending = mockMvc.perform(get("/api/v1/audit-logs/export")
                        .header("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, GATEWAY_SECRET))
                        .header("X-Tenant-Id", tenantId.toString()))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(pending))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/x-ndjson"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("order.created")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("payment.completed")));
        verify(auditEventRepository).findByTenantIdOrderByTimestampAsc(eq(tenantId), eq(firstPage));
        verify(auditEventRepository).findByTenantIdOrderByTimestampAsc(eq(tenantId), eq(secondPage));
    }
}
