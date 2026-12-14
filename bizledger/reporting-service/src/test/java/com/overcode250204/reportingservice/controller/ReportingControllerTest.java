package com.overcode250204.reportingservice.controller;

import com.overcode250204.reportingservice.dto.DashboardResponse;
import com.overcode250204.reportingservice.service.ReportingQueryService;
import com.overcode250204.reportingservice.service.RevenueWorkbookExporter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ReportingControllerTest {
    @Mock ReportingQueryService queryService;
    @Mock RevenueWorkbookExporter workbookExporter;
    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ReportingController(queryService, workbookExporter)).build();
    }

    @Test
    void exposesTenantDashboardWithDateFilter() throws Exception {
        UUID tenant = UUID.randomUUID();
        when(queryService.dashboard(tenant, LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-10")))
                .thenReturn(new DashboardResponse(List.of(), List.of(), List.of(), null, 0L, null, null, null,
                        LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-10"), null,
                        List.of("lowStockCount", "activeReservations", "p95LatencyMs", "tracesLast24h")));

        mockMvc.perform(get("/api/v1/reports/dashboard").header("X-Tenant-Id", tenant)
                        .param("from", "2026-11-01").param("to", "2026-11-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.from").value("2026-11-01"))
                .andExpect(jsonPath("$.data.lowStockCount").value(nullValue()));
    }

    @Test
    void exportRouteReturnsXlsxAttachmentAndScopesByTenant() throws Exception {
        UUID tenant = UUID.randomUUID();
        byte[] xlsx = new byte[] {'P', 'K', 3, 4};
        when(workbookExporter.export(tenant, LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-10"), "strong-test-password"))
                .thenReturn(xlsx);

        mockMvc.perform(get("/api/v1/reports/revenue/export-excel").header("X-Tenant-Id", tenant)
                        .header("X-Export-Password", "strong-test-password")
                        .param("from", "2026-11-01").param("to", "2026-11-10"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"bizledger-revenue-2026-11-01-to-2026-11-10.xlsx\""));

        verify(workbookExporter).export(tenant, LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-10"), "strong-test-password");
    }
}
