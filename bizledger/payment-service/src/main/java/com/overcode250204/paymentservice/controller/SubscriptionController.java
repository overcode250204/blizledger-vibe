package com.overcode250204.paymentservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.paymentservice.dto.CreateSubscriptionRequest;
import com.overcode250204.paymentservice.service.IPaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {
    private final IPaymentService paymentService;

    @GetMapping
    @PreAuthorize("hasAuthority('payment:read')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getSubscriptions(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(paymentService.getSubscriptions(tenantId)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('payment:write')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> createSubscription(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @Valid @RequestBody CreateSubscriptionRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Subscription created successfully",
                paymentService.createSubscription(tenantId, request)));
    }

    @PostMapping("/{subscriptionId}/cancel")
    @PreAuthorize("hasAuthority('payment:write')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> cancelSubscription(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID subscriptionId,
            @RequestParam(defaultValue = "false") boolean immediately) {
        return ResponseEntity.ok(ApiResponse.success("Subscription cancellation accepted",
                paymentService.cancelSubscription(tenantId, subscriptionId, immediately)));
    }
}
