package com.overcode250204.paymentservice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import com.overcode250204.paymentservice.entity.Subscription;
import com.overcode250204.paymentservice.repository.SubscriptionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@TestPropertySource(properties = "bizledger.gateway.shared-secret=test-only-gateway-shared-secret-minimum-32-bytes")
class PaymentSubscriptionIntegrationTest {
    private static final String GATEWAY_SECRET = "test-only-gateway-shared-secret-minimum-32-bytes";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Test
    void subscriptionCreateCancelIsTenantScopedAndRepeatedCancellationIsIdempotent() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        MvcResult createdResult = mockMvc.perform(post("/api/v1/subscriptions")
                        .header("X-BizLedger-Identity", signedIdentity(tenantId, "payment:write"))
                        .header("X-Tenant-Id", tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "plan": "Annual Pro",
                                  "customer": "%s",
                                  "amount": 123.4500,
                                  "currency": "USD",
                                  "billingCycle": "YEARLY"
                                }
                                """.formatted(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.plan").value("Annual Pro"))
                .andExpect(jsonPath("$.data.customer").value(customerId.toString()))
                .andExpect(jsonPath("$.data.currency").value("USD"))
                .andExpect(jsonPath("$.data.status").value("active"))
                .andReturn();

        JsonNode created = objectMapper.readTree(createdResult.getResponse().getContentAsString()).path("data");
        UUID subscriptionId = UUID.fromString(created.path("id").asText());
        String nextBillingAt = created.path("nextBillingAt").asText();
        assertNotNull(nextBillingAt);
        assertTrue(OffsetDateTime.parse(nextBillingAt).isAfter(OffsetDateTime.now().plusMonths(11)));
        Subscription persisted = subscriptionRepository.findById(subscriptionId).orElseThrow();
        assertEquals("ACTIVE", persisted.getStatus());
        assertEquals(0, persisted.getPrice().compareTo(new java.math.BigDecimal("123.4500")));

        UUID otherTenant = UUID.randomUUID();
        mockMvc.perform(post("/api/v1/subscriptions/{subscriptionId}/cancel", subscriptionId)
                        .param("immediately", "false")
                        .header("X-BizLedger-Identity", signedIdentity(otherTenant, "payment:write"))
                        .header("X-Tenant-Id", otherTenant.toString()))
                .andExpect(status().isNotFound());
        assertEquals("ACTIVE", subscriptionRepository.findById(subscriptionId).orElseThrow().getStatus());

        mockMvc.perform(post("/api/v1/subscriptions/{subscriptionId}/cancel", subscriptionId)
                        .param("immediately", "false")
                        .header("X-BizLedger-Identity", signedIdentity(tenantId, "payment:write"))
                        .header("X-Tenant-Id", tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("cancelled"))
                .andExpect(jsonPath("$.data.nextBillingAt").value(nextBillingAt));

        Subscription scheduled = subscriptionRepository.findById(subscriptionId).orElseThrow();
        OffsetDateTime scheduledAt = scheduled.getCanceledAt();
        assertEquals("CANCEL_AT_PERIOD_END", scheduled.getStatus());
        assertNotNull(scheduledAt);

        mockMvc.perform(post("/api/v1/subscriptions/{subscriptionId}/cancel", subscriptionId)
                        .param("immediately", "false")
                        .header("X-BizLedger-Identity", signedIdentity(tenantId, "payment:write"))
                        .header("X-Tenant-Id", tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nextBillingAt").value(nextBillingAt));
        assertEquals(scheduledAt, subscriptionRepository.findById(subscriptionId).orElseThrow().getCanceledAt());

        mockMvc.perform(post("/api/v1/subscriptions/{subscriptionId}/cancel", subscriptionId)
                        .param("immediately", "true")
                        .header("X-BizLedger-Identity", signedIdentity(tenantId, "payment:write"))
                        .header("X-Tenant-Id", tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("cancelled"))
                .andExpect(jsonPath("$.data.nextBillingAt").value(nullValue()));
        assertEquals("CANCELLED", subscriptionRepository.findById(subscriptionId).orElseThrow().getStatus());
    }

    @Test
    void rejectsInvalidSubscriptionAmountAtTheHttpBoundary() throws Exception {
        UUID tenantId = UUID.randomUUID();
        mockMvc.perform(post("/api/v1/subscriptions")
                        .header("X-BizLedger-Identity", signedIdentity(tenantId, "payment:write"))
                        .header("X-Tenant-Id", tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "plan": "Invalid Plan",
                                  "customer": "%s",
                                  "amount": 0,
                                  "currency": "USD"
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity());
    }

    private static String signedIdentity(UUID tenantId, String permission) {
        GatewayIdentityContext context = new GatewayIdentityContext(
                UUID.randomUUID().toString(),
                tenantId.toString(),
                "subscription-test@example.test",
                List.of("ADMIN"),
                List.of(permission),
                Instant.now().getEpochSecond());
        return GatewayIdentityContextSigner.sign(context, GATEWAY_SECRET);
    }
}
