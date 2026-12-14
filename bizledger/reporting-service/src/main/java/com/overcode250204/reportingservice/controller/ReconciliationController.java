package com.overcode250204.reportingservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.reportingservice.dto.ReconciliationResponse;
import com.overcode250204.reportingservice.service.ReportingQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
public class ReconciliationController {
    private final ReportingQueryService queryService;

    @PostMapping("/trigger-reconciliation")
    @PreAuthorize("hasAuthority('jobs:trigger')")
    public ResponseEntity<ApiResponse<ReconciliationResponse>> triggerReconciliation(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success("Reconciliation finished",
                queryService.triggerReconciliation(tenantId)));
    }
}
