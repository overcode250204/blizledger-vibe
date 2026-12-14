package com.overcode250204.paymentservice.service.impl;

import com.overcode250204.common.exception.DuplicateResourceException;
import com.overcode250204.common.exception.InvalidStateException;
import com.overcode250204.paymentservice.dto.SandboxWebhookResponse;
import com.overcode250204.paymentservice.entity.Invoice;
import com.overcode250204.paymentservice.entity.PaymentTransaction;
import com.overcode250204.paymentservice.entity.PaymentWebhookEvent;
import com.overcode250204.paymentservice.exception.InvalidPaymentWebhookSignatureException;
import com.overcode250204.paymentservice.exception.InvoiceNotFoundException;
import com.overcode250204.paymentservice.exception.PaymentErrorCode;
import com.overcode250204.paymentservice.exception.PaymentGatewayUnavailableException;
import com.overcode250204.paymentservice.exception.PaymentTransactionNotFoundException;
import com.overcode250204.paymentservice.gateway.PaymentGateway;
import com.overcode250204.paymentservice.outbox.OutboxHelper;
import com.overcode250204.paymentservice.repository.InvoiceRepository;
import com.overcode250204.paymentservice.repository.PaymentTransactionRepository;
import com.overcode250204.paymentservice.security.PaymentWebhookSigner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentWebhookService {

    private final PaymentTransactionRepository transactionRepository;
    private final InvoiceRepository invoiceRepository;
    private final OutboxHelper outboxHelper;
    private final PaymentGateway paymentGateway;
    private final PaymentWebhookSigner webhookSigner;

    /** Simulates one sandbox provider callback; this is not an external-provider webhook endpoint. */
    @Transactional
    public SandboxWebhookResponse simulateSandboxSuccess(UUID tenantId, String idempotencyKey, String traceId) {
        return simulateSandboxOutcome(tenantId, idempotencyKey, traceId, "SUCCESS");
    }

    /** Simulates a signed sandbox provider decline callback. */
    @Transactional
    public SandboxWebhookResponse simulateSandboxFailure(UUID tenantId, String idempotencyKey, String traceId) {
        return simulateSandboxOutcome(tenantId, idempotencyKey, traceId, "FAILED");
    }

    private SandboxWebhookResponse simulateSandboxOutcome(
            UUID tenantId, String idempotencyKey, String traceId, String outcome) {
        if (!paymentGateway.isSandbox()) {
            throw new PaymentGatewayUnavailableException();
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 80) {
            throw new InvalidStateException(PaymentErrorCode.INVALID_PAYMENT_REQUEST);
        }

        String referenceNo = "sandbox:" + idempotencyKey;
        PaymentTransaction transaction = transactionRepository.findByReferenceNoForUpdate(referenceNo)
                .orElseThrow(() -> new PaymentTransactionNotFoundException(referenceNo));

        if (!tenantId.equals(transaction.getTenantId())) {
            throw new InvalidPaymentWebhookSignatureException();
        }
        if (outcome.equals(transaction.getStatus())) {
            return response(transaction, idempotencyKey, "duplicate_ignored");
        }
        if (!"PENDING".equals(transaction.getStatus())) {
            throw new DuplicateResourceException(PaymentErrorCode.PAYMENT_ALREADY_PROCESSED);
        }

        PaymentWebhookEvent event = new PaymentWebhookEvent(
                UUID.randomUUID().toString(),
                transaction.getReferenceNo(),
                transaction.getTenantId(),
                transaction.getInvoiceId(),
                transaction.getAmount(),
                outcome);
        String signature = webhookSigner.sign(event);
        applySignedSandboxEvent(transaction, event, signature, traceId);
        return response(transaction, idempotencyKey, outcome.equals("SUCCESS") ? "succeeded" : "failed");
    }

    private void applySignedSandboxEvent(
            PaymentTransaction transaction,
            PaymentWebhookEvent event,
            String signature,
            String traceId) {
        if (!webhookSigner.verify(event, signature)
                || (!"SUCCESS".equals(event.status()) && !"FAILED".equals(event.status()))
                || !transaction.getReferenceNo().equals(event.referenceNo())
                || !transaction.getTenantId().equals(event.tenantId())
                || !transaction.getInvoiceId().equals(event.invoiceId())
                || transaction.getAmount().compareTo(event.amount()) != 0) {
            throw new InvalidPaymentWebhookSignatureException();
        }

        Invoice invoice = invoiceRepository.findByIdAndTenantIdForUpdate(
                        transaction.getInvoiceId(), transaction.getTenantId())
                .orElseThrow(() -> new InvoiceNotFoundException(transaction.getInvoiceId()));
        boolean invoicePending = "PENDING_PAYMENT".equals(invoice.getStatus());
        boolean invoiceWasCancelled = "CANCELLED".equals(invoice.getStatus());
        boolean providerConfirmedSuccess = "SUCCESS".equals(event.status());
        if ((!invoicePending && !(invoiceWasCancelled && providerConfirmedSuccess))
                || invoice.getAmount().compareTo(event.amount()) != 0) {
            throw new DuplicateResourceException(PaymentErrorCode.INVOICE_ALREADY_PAID);
        }

        boolean succeeded = providerConfirmedSuccess;
        transaction.setStatus(event.status());
        transactionRepository.save(transaction);
        invoice.setStatus(succeeded ? "PAID" : invoiceWasCancelled ? "CANCELLED" : "PAYMENT_FAILED");
        invoiceRepository.save(invoice);
        outboxHelper.saveEvent("payment.events", succeeded ? "payment.succeeded" : "payment.failed", "payment-service",
                transaction.getTenantId(), traceId, failedOrSucceededPayload(transaction, invoice, succeeded));
    }

    private static Map<String, Object> failedOrSucceededPayload(
            PaymentTransaction transaction, Invoice invoice, boolean succeeded) {
        if (succeeded) {
            return Map.of(
                        "invoiceId", transaction.getInvoiceId().toString(),
                        "orderId", invoice.getOrderId().toString(),
                        "tenantId", transaction.getTenantId().toString(),
                        "referenceNo", transaction.getReferenceNo(),
                        "amount", transaction.getAmount().toPlainString(),
                        "currency", invoice.getCurrency());
        }
        return Map.of(
                "invoiceId", transaction.getInvoiceId().toString(),
                "orderId", invoice.getOrderId().toString(),
                "tenantId", transaction.getTenantId().toString(),
                "reason", "PAYMENT_DECLINED");
    }

    private static SandboxWebhookResponse response(
            PaymentTransaction transaction,
            String idempotencyKey,
            String status) {
        return new SandboxWebhookResponse(
                transaction.getId(),
                transaction.getInvoiceId(),
                "SANDBOX",
                idempotencyKey,
                status,
                transaction.getAmount(),
                transaction.getProcessedAt());
    }
}
