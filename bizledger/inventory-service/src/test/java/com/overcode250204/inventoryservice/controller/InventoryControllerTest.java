package com.overcode250204.inventoryservice.controller;

import com.overcode250204.inventoryservice.entity.InventoryItem;
import com.overcode250204.inventoryservice.service.IInventoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class InventoryControllerTest {

    @Mock
    private IInventoryService inventoryService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new InventoryController(inventoryService)).build();
    }

    @Test
    void adjustsInventoryThroughBaselineProductPath() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        InventoryItem item = InventoryItem.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .productId(productId)
                .sku("SKU-1")
                .availableQty(12)
                .reservedQty(0)
                .build();
        when(inventoryService.adjust(tenantId, productId, 3, "cycle-count")).thenReturn(item);

        mockMvc.perform(post("/api/v1/inventory/{productId}/adjust", productId)
                        .header("X-Tenant-Id", tenantId)
                        .param("delta", "3")
                        .param("reason", "cycle-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productId").value(productId.toString()));

        verify(inventoryService).adjust(tenantId, productId, 3, "cycle-count");
    }

    @Test
    void retainsLegacyAdjustmentPathForExistingClients() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        when(inventoryService.adjust(tenantId, productId, -2, "damage")).thenReturn(InventoryItem.builder()
                .tenantId(tenantId).productId(productId).availableQty(8).reservedQty(0).build());

        mockMvc.perform(post("/api/v1/inventory/adjust")
                        .header("X-Tenant-Id", tenantId)
                        .param("productId", productId.toString())
                        .param("delta", "-2")
                        .param("reason", "damage"))
                .andExpect(status().isOk());

        verify(inventoryService).adjust(tenantId, productId, -2, "damage");
    }
}
