package com.overcode250204.paymentservice.service.impl;

import com.overcode250204.paymentservice.exception.InvoiceNotFoundException;
import com.overcode250204.paymentservice.exception.PaymentTransactionNotFoundException;
import com.overcode250204.paymentservice.exception.PaymentDeclinedException;
import com.overcode250204.paymentservice.exception.PaymentGatewayUnavailableException;
import com.overcode250204.paymentservice.exception.PaymentErrorCode;
import com.overcode250204.paymentservice.exception.SubscriptionNotFoundException;
import com.overcode250204.common.annotation.AuditLog;
import com.overcode250204.common.exception.DuplicateResourceException;
import com.overcode250204.common.exception.InvalidStateException;

import com.overcode250204.paymentservice.entity.Invoice;
import com.overcode250204.paymentservice.entity.PaymentTransaction;
import com.overcode250204.paymentservice.entity.Subscription;
import com.overcode250204.paymentservice.dto.CreateSubscriptionRequest;
import com.overcode250204.paymentservice.dto.FxRateSnapshot;
import com.overcode250204.paymentservice.gateway.PaymentAuthorizationRequest;
import com.overcode250204.paymentservice.gateway.PaymentAuthorizationResult;
import com.overcode250204.paymentservice.gateway.PaymentGateway;
import com.overcode250204.paymentservice.gateway.PaymentRefundRequest;
import com.overcode250204.paymentservice.gateway.FxRateProvider;
import com.overcode250204.paymentservice.outbox.OutboxHelper;
import com.overcode250204.paymentservice.repository.InvoiceRepository;
import com.overcode250204.paymentservice.repository.PaymentTransactionRepository;
import com.overcode250204.paymentservice.repository.SubscriptionRepository;
import com.overcode250204.paymentservice.service.IPaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService implements IPaymentService {

    private final InvoiceRepository invoiceRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final OutboxHelper outboxHelper;
    private final PaymentGateway paymentGateway;
    private final SubscriptionRepository subscriptionRepository;
    private final FxRateProvider fxRateProvider;

    @Override
    @Transactional
    public void createInvoice(UUID tenantId, UUID orderId, BigDecimal amount, String currency, String traceId) {
        log.info("[Saga Participant] Creating invoice for order={} tenant={}", orderId, tenantId);

        Invoice invoice = Invoice.builder()
                .tenantId(tenantId)
                .orderId(orderId)
                .amount(amount)
                .currency(currency)
                .status("PENDING_PAYMENT")
                .build();

        invoiceRepository.save(invoice);

        publishOutbox(tenantId, "invoice.created", invoice.getId(), traceId, Map.of(
                "invoiceId", invoice.getId().toString(),
                "orderId", orderId.toString(),
                "amount", amount.toPlainString(),
                "currency", currency,
                "tenantId", tenantId.toString()));
    }

    @Override
    @Transactional
    public void handleOrderCancelled(UUID tenantId, UUID orderId) {
        invoiceRepository.findByOrderIdAndTenantIdForUpdate(orderId, tenantId).ifPresent(invoice -> {
            if ("PENDING_PAYMENT".equals(invoice.getStatus())) {
                invoice.setStatus("CANCELLED");
                invoiceRepository.save(invoice);
            } else if ("PAID".equals(invoice.getStatus())) {
                PaymentTransaction transaction = transactionRepository
                        .findSuccessfulByInvoiceAndTenantForUpdate(invoice.getId(), tenantId)
                        .orElseThrow(() -> new IllegalStateException(
                                "Paid invoice has no successful payment transaction"));
                refundCapturedPayment(tenantId, invoice, transaction, invoice.getAmount());
            }
        });
    }

    @Override
    @Transactional
    public void refundPaymentForOrder(UUID tenantId, UUID orderId) {
        handleOrderCancelled(tenantId, orderId);
    }

    @Override
    @Transactional(noRollbackFor = PaymentDeclinedException.class)
    @AuditLog(action = "PAYMENT_PROCESSED", resource = "payment")
    public PaymentTransaction processPayment(UUID tenantId, UUID invoiceId, BigDecimal amount, String method,
                                             String referenceNo, String traceId) {
        log.info("[Payment] Processing payment transaction for invoice={} referenceNo={}", invoiceId,
                referenceNo);

        if (amount == null || amount.signum() <= 0) {
            throw new InvalidStateException(PaymentErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }
        if (method == null || method.isBlank() || referenceNo == null || referenceNo.isBlank()) {
            throw new InvalidStateException(PaymentErrorCode.INVALID_PAYMENT_REQUEST);
        }

        var existingTransaction = transactionRepository.findByReferenceNo(referenceNo);
        if (existingTransaction.isPresent()) {
            PaymentTransaction existing = existingTransaction.get();
            boolean sameRequest = existing.getTenantId().equals(tenantId)
                    && existing.getInvoiceId().equals(invoiceId)
                    && existing.getAmount().compareTo(amount) == 0
                    && existing.getPaymentMethod().equals(method)
                    && "SUCCESS".equals(existing.getStatus());
            if (sameRequest) {
                return existing;
            }
            throw new DuplicateResourceException(PaymentErrorCode.PAYMENT_ALREADY_PROCESSED);
        }

        Invoice invoice = invoiceRepository.findByIdAndTenantIdForUpdate(invoiceId, tenantId)
                .orElseThrow(() -> new InvoiceNotFoundException(invoiceId));

        if (!"PENDING_PAYMENT".equals(invoice.getStatus())) {
            throw new DuplicateResourceException(PaymentErrorCode.INVOICE_ALREADY_PAID);
        }
        if (invoice.getAmount().compareTo(amount) != 0) {
            throw new InvalidStateException(PaymentErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }

        PaymentAuthorizationResult authorization = paymentGateway.authorize(
                new PaymentAuthorizationRequest(tenantId, invoiceId, amount, method, referenceNo));
        if (authorization == null || !authorization.approved()) {
            String safeReason = "PAYMENT_DECLINED";
            PaymentTransaction failedTransaction = PaymentTransaction.builder()
                    .id(UUID.randomUUID())
                    .tenantId(tenantId)
                    .invoiceId(invoiceId)
                    .amount(amount)
                    .paymentMethod(method)
                    .referenceNo(referenceNo)
                    .status("FAILED")
                    .processedAt(OffsetDateTime.now())
                    .build();
            transactionRepository.save(failedTransaction);
            invoice.setStatus("PAYMENT_FAILED");
            invoiceRepository.save(invoice);
            publishOutbox(tenantId, "payment.failed", invoice.getOrderId(), traceId, Map.of(
                    "invoiceId", invoiceId.toString(),
                    "orderId", invoice.getOrderId().toString(),
                    "tenantId", tenantId.toString(),
                    "reason", safeReason));
            throw new PaymentDeclinedException(authorization == null
                    ? "Payment provider returned no authorization result."
                    : authorization.message());
        }

        PaymentTransaction transaction = PaymentTransaction.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .invoiceId(invoiceId)
                .amount(amount)
                .paymentMethod(method)
                .referenceNo(referenceNo)
                .status("SUCCESS")
                .processedAt(OffsetDateTime.now())
                .build();

        PaymentTransaction savedTransaction = transactionRepository.save(transaction);

        invoice.setStatus("PAID");
        invoiceRepository.save(invoice);

        publishOutbox(tenantId, "payment.succeeded", invoice.getOrderId(), traceId, Map.of(
                "invoiceId", invoiceId.toString(),
                "orderId", invoice.getOrderId().toString(),
                "tenantId", tenantId.toString(),
                "referenceNo", referenceNo,
                "amount", amount.toPlainString(),
                "currency", invoice.getCurrency()));
        return savedTransaction;
    }

    @Override
    @Transactional
    public PaymentTransaction createSandboxPayment(UUID tenantId, UUID invoiceId, String idempotencyKey,
                                                   String traceId) {
        if (!paymentGateway.isSandbox()) {
            throw new PaymentGatewayUnavailableException();
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 80) {
            throw new InvalidStateException(PaymentErrorCode.INVALID_PAYMENT_REQUEST);
        }

        String referenceNo = "sandbox:" + idempotencyKey;
        var existingTransaction = transactionRepository.findByReferenceNo(referenceNo);
        if (existingTransaction.isPresent()) {
            PaymentTransaction existing = existingTransaction.get();
            if (existing.getTenantId().equals(tenantId)
                    && existing.getInvoiceId().equals(invoiceId)
                    && ("PENDING".equals(existing.getStatus()) || "SUCCESS".equals(existing.getStatus()))) {
                return existing;
            }
            throw new DuplicateResourceException(PaymentErrorCode.PAYMENT_ALREADY_PROCESSED);
        }

        Invoice invoice = invoiceRepository.findByIdAndTenantIdForUpdate(invoiceId, tenantId)
                .orElseThrow(() -> new InvoiceNotFoundException(invoiceId));
        if (!"PENDING_PAYMENT".equals(invoice.getStatus())) {
            throw new DuplicateResourceException(PaymentErrorCode.INVOICE_ALREADY_PAID);
        }

        PaymentAuthorizationRequest intentRequest = new PaymentAuthorizationRequest(
                tenantId, invoiceId, invoice.getAmount(), "SANDBOX", referenceNo);
        PaymentAuthorizationResult intent = paymentGateway.createIntent(intentRequest);
        if (intent == null || !intent.approved()) {
            throw new PaymentDeclinedException(intent == null
                    ? "Payment provider returned no intent result."
                    : intent.message());
        }

        PaymentTransaction transaction = PaymentTransaction.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .invoiceId(invoiceId)
                .amount(invoice.getAmount())
                .paymentMethod("SANDBOX")
                .referenceNo(referenceNo)
                .status("PENDING")
                .processedAt(OffsetDateTime.now())
                .build();
        return transactionRepository.save(transaction);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentTransaction> getPayments(UUID tenantId) {
        return transactionRepository.findByTenantId(tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Invoice> getInvoices(UUID tenantId) {
        return invoiceRepository.findByTenantId(tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public Invoice getInvoice(UUID tenantId, UUID invoiceId) {
        return invoiceRepository.findByIdAndTenantId(invoiceId, tenantId)
                .orElseThrow(() -> new InvoiceNotFoundException(invoiceId));
    }

    @Override
    @Transactional
    public Map<String, Object> refundPayment(UUID tenantId, UUID paymentId, BigDecimal amount) {
        PaymentTransaction initial = transactionRepository.findByIdAndTenantId(paymentId, tenantId)
                .orElseThrow(() -> new PaymentTransactionNotFoundException(paymentId));
        Invoice invoice = invoiceRepository.findByIdAndTenantIdForUpdate(initial.getInvoiceId(), tenantId)
                .orElseThrow(() -> new InvoiceNotFoundException(initial.getInvoiceId()));
        PaymentTransaction tx = transactionRepository.findByIdAndTenantIdForUpdate(paymentId, tenantId)
                .orElseThrow(() -> new PaymentTransactionNotFoundException(paymentId));

        if (!"SUCCESS".equals(tx.getStatus())
                || !"PAID".equals(invoice.getStatus())
                || amount == null
                || amount.signum() <= 0
                || tx.getAmount().compareTo(amount) != 0) {
            throw new InvalidStateException(PaymentErrorCode.REFUND_NOT_ELIGIBLE);
        }

        return refundCapturedPayment(tenantId, invoice, tx, amount);
    }

    private Map<String, Object> refundCapturedPayment(
            UUID tenantId, Invoice invoice, PaymentTransaction tx, BigDecimal amount) {
        String refundReference = "refund:" + tx.getReferenceNo();
        PaymentAuthorizationResult authorization = paymentGateway.refund(new PaymentRefundRequest(
                tenantId, tx.getId(), tx.getInvoiceId(), amount, refundReference));
        if (authorization == null || !authorization.approved()
                || authorization.providerReference() == null || authorization.providerReference().isBlank()) {
            throw new PaymentDeclinedException(authorization == null
                    ? "Payment provider returned no refund authorization result."
                    : authorization.message());
        }

        tx.setStatus("REFUNDED");
        transactionRepository.save(tx);
        invoice.setStatus("REFUNDED");
        invoiceRepository.save(invoice);
        publishOutbox(tenantId, "payment.refunded", tx.getInvoiceId(), null, Map.of(
                "paymentId", tx.getId().toString(),
                "invoiceId", tx.getInvoiceId().toString(),
                "amount", amount.toPlainString()));

        return Map.of(
                "refundId", authorization.providerReference(),
                "paymentId", tx.getId().toString(),
                "status", "SUCCESS",
                "refundedAmount", amount);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getSubscriptions(UUID tenantId) {
        return subscriptionRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(this::toSubscriptionResponse)
                .toList();
    }

    @Override
    @Transactional
    public Map<String, Object> createSubscription(UUID tenantId, CreateSubscriptionRequest request) {
        if (request == null || request.plan() == null || request.plan().isBlank()
                || request.customer() == null || request.customer().isBlank()
                || request.amount() == null || request.amount().signum() <= 0
                || request.amount().precision() > 18 || request.amount().scale() > 4
                || request.currency() == null || request.currency().isBlank()) {
            throw new InvalidStateException(PaymentErrorCode.INVALID_SUBSCRIPTION_REQUEST);
        }

        UUID customerId;
        try {
            customerId = UUID.fromString(request.customer().trim());
        } catch (IllegalArgumentException exception) {
            throw new InvalidStateException(PaymentErrorCode.INVALID_SUBSCRIPTION_REQUEST);
        }

        String currencyCode = request.currency().trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(currencyCode);
        } catch (IllegalArgumentException exception) {
            throw new InvalidStateException(PaymentErrorCode.INVALID_SUBSCRIPTION_REQUEST);
        }

        String billingCycle = request.billingCycle() == null || request.billingCycle().isBlank()
                ? "MONTHLY"
                : request.billingCycle().trim().toUpperCase(Locale.ROOT);
        if (!"MONTHLY".equals(billingCycle) && !"YEARLY".equals(billingCycle)) {
            throw new InvalidStateException(PaymentErrorCode.INVALID_SUBSCRIPTION_REQUEST);
        }

        OffsetDateTime now = databaseTimestamp(OffsetDateTime.now());
        OffsetDateTime periodEnd = "YEARLY".equals(billingCycle) ? now.plusYears(1) : now.plusMonths(1);
        Subscription subscription = Subscription.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .customerId(customerId)
                .planName(request.plan().trim())
                .status("ACTIVE")
                .price(request.amount())
                .currency(currencyCode)
                .billingCycle(billingCycle)
                .startedAt(now)
                .currentPeriodStart(now)
                .currentPeriodEnd(periodEnd)
                .createdAt(now)
                .build();
        return toSubscriptionResponse(subscriptionRepository.save(subscription));
    }

    @Override
    @Transactional
    public Map<String, Object> cancelSubscription(UUID tenantId, UUID subscriptionId, boolean immediately) {
        Subscription subscription = subscriptionRepository.findByIdAndTenantIdForUpdate(subscriptionId, tenantId)
                .orElseThrow(() -> new SubscriptionNotFoundException(subscriptionId));

        OffsetDateTime now = databaseTimestamp(OffsetDateTime.now());
        String status = subscription.getStatus();
        if ("CANCELLED".equals(status)
                || ("CANCEL_AT_PERIOD_END".equals(status) && !immediately)) {
            return toSubscriptionResponse(subscription);
        }

        subscription.setCanceledAt(now);
        if (immediately) {
            subscription.setStatus("CANCELLED");
            subscription.setCurrentPeriodEnd(now);
        } else {
            subscription.setStatus("CANCEL_AT_PERIOD_END");
        }
        return toSubscriptionResponse(subscriptionRepository.save(subscription));
    }

    @Override
    public FxRateSnapshot getFxRates(UUID tenantId) {
        return fxRateProvider.getRates(tenantId, "USD");
    }

    private void publishOutbox(UUID tenantId, String eventType, UUID entityId, String traceId,
                               Map<String, Object> data) {
        outboxHelper.saveEvent("payment.events", eventType, "payment-service", tenantId, traceId, data);
    }

    private Map<String, Object> toSubscriptionResponse(Subscription subscription) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", subscription.getId().toString());
        response.put("customer", subscription.getCustomerId().toString());
        response.put("plan", subscription.getPlanName());
        response.put("amount", subscription.getPrice());
        response.put("currency", subscription.getCurrency());
        response.put("status", "ACTIVE".equals(subscription.getStatus())
                ? "active"
                : "PAST_DUE".equals(subscription.getStatus())
                        ? "past_due"
                        : "CANCEL_AT_PERIOD_END".equals(subscription.getStatus())
                                ? "cancel_at_period_end"
                                : "cancelled");
        response.put("nextBillingAt", "CANCELLED".equals(subscription.getStatus())
                ? null
                : subscription.getCurrentPeriodEnd().toString());
        response.put("createdAt", subscription.getCreatedAt().toString());
        response.put("billingCycle", subscription.getBillingCycle());
        return response;
    }

    private static OffsetDateTime databaseTimestamp(OffsetDateTime value) {
        return value.withNano((value.getNano() / 1_000) * 1_000);
    }
}
