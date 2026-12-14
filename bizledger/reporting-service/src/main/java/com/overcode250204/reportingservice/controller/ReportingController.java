package com.overcode250204.reportingservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.reportingservice.dto.DashboardResponse;
import com.overcode250204.reportingservice.service.ReportingQueryService;
import com.overcode250204.reportingservice.service.RevenueWorkbookExporter;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportingController {
    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReportingQueryService queryService;
    private final RevenueWorkbookExporter workbookExporter;

    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('reports:read')")
    public ResponseEntity<ApiResponse<DashboardResponse>> dashboard(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(queryService.dashboard(tenantId, from, to)));
    }

    @GetMapping(value = "/revenue/export-excel", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    @PreAuthorize("hasAuthority('reports:export')")
    public ResponseEntity<byte[]> exportRevenue(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader("X-Export-Password") String exportPassword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to == null ? LocalDate.now(ZoneOffset.UTC) : to;
        LocalDate start = from == null ? end.minusDays(13) : from;
        String filename = "bizledger-revenue-" + start + "-to-" + end + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(workbookExporter.export(tenantId, start, end, exportPassword));
    }
}
