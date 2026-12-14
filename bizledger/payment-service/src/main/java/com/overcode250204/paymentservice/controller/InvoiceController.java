package com.overcode250204.paymentservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.paymentservice.entity.Invoice;
import com.overcode250204.paymentservice.service.IPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoices")
@RequiredArgsConstructor
public class InvoiceController {

    private final IPaymentService paymentService;

    @GetMapping
    @PreAuthorize("hasAuthority('payment:read')")
    public ResponseEntity<ApiResponse<List<Invoice>>> getInvoices(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(paymentService.getInvoices(tenantId)));
    }

    @GetMapping("/{invoiceId}")
    @PreAuthorize("hasAuthority('payment:read')")
    public ResponseEntity<ApiResponse<Invoice>> getInvoice(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID invoiceId) {
        return ResponseEntity.ok(ApiResponse.success(paymentService.getInvoice(tenantId, invoiceId)));
    }
}
