package com.overcode250204.reportingservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.reportingservice.dto.BankFeedStatusResponse;
import com.overcode250204.reportingservice.dto.BankFeedSyncResponse;
import com.overcode250204.reportingservice.dto.ManualBankReconciliationRequest;
import com.overcode250204.reportingservice.entity.BankFeedAuditEvent;
import com.overcode250204.reportingservice.entity.BankFeedTransactionRecord;
import com.overcode250204.reportingservice.service.BankFeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import java.util.List;

import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/jobs/bank-feed")
@RequiredArgsConstructor
public class BankFeedController {
    private final BankFeedService bankFeedService;

    @GetMapping
    @PreAuthorize("hasAuthority('reports:read')")
    public ResponseEntity<ApiResponse<BankFeedStatusResponse>> status(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(bankFeedService.status(tenantId)));
    }

    @PostMapping("/sync")
    @PreAuthorize("hasAuthority('jobs:trigger')")
    public ResponseEntity<ApiResponse<BankFeedSyncResponse>> sync(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader("X-User-Id") UUID actorUserId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    OffsetDateTime fromInclusive,
            @RequestParam(required = false) String cursor) {
        return ResponseEntity.ok(ApiResponse.success(
                bankFeedService.sync(tenantId, actorUserId, fromInclusive, cursor)));
    }

    @GetMapping("/transactions")
    @PreAuthorize("hasAuthority('reports:read')")
    public ResponseEntity<ApiResponse<List<BankFeedTransactionRecord>>> transactions(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(bankFeedService.transactions(tenantId, status)));
    }

    @PostMapping("/transactions/{transactionId}/reconcile")
    @PreAuthorize("hasAuthority('jobs:trigger')")
    public ResponseEntity<ApiResponse<BankFeedTransactionRecord>> manuallyMatch(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader("X-User-Id") UUID actorUserId,
            @PathVariable UUID transactionId,
            @Valid @RequestBody ManualBankReconciliationRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Bank transaction reconciled",
                bankFeedService.manuallyMatch(tenantId, actorUserId, transactionId, request)));
    }

    @GetMapping("/audit")
    @PreAuthorize("hasAuthority('reports:read')")
    public ResponseEntity<ApiResponse<List<BankFeedAuditEvent>>> audit(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(bankFeedService.auditHistory(tenantId)));
    }
}
