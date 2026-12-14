package com.overcode250204.paymentservice;

import com.overcode250204.common.exception.InvalidStateException;
import com.overcode250204.paymentservice.entity.Invoice;
import com.overcode250204.paymentservice.entity.PaymentTransaction;
import com.overcode250204.paymentservice.controller.PaymentController;
import com.overcode250204.paymentservice.dto.SandboxPaymentRequest;
import com.overcode250204.paymentservice.dto.SandboxWebhookRequest;
import com.overcode250204.paymentservice.exception.PaymentGatewayUnavailableException;
import com.overcode250204.paymentservice.exception.PaymentDeclinedException;
import com.overcode250204.paymentservice.gateway.PaymentAuthorizationRequest;
import com.overcode250204.paymentservice.gateway.PaymentAuthorizationResult;
import com.overcode250204.paymentservice.gateway.PaymentGateway;
import com.overcode250204.paymentservice.outbox.OutboxHelper;
import com.overcode250204.paymentservice.repository.InvoiceRepository;
import com.overcode250204.paymentservice.repository.PaymentTransactionRepository;
import com.overcode250204.paymentservice.repository.SubscriptionRepository;
import com.overcode250204.paymentservice.service.impl.PaymentService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentProcessingServiceTest {

    @Test
    void mockCreateRouteIsExplicitAndPaymentWriteProtected() throws Exception {
        var route = PaymentController.class.getDeclaredMethod(
                "createSandboxPayment", UUID.class, String.class, SandboxPaymentRequest.class);

        assertEquals("/api/v1/payments", PaymentController.class.getAnnotation(RequestMapping.class).value()[0]);
        assertEquals("/mock-create", route.getAnnotation(PostMapping.class).value()[0]);
        assertEquals("hasAuthority('payment:write')", route.getAnnotation(
                org.springframework.security.access.prepost.PreAuthorize.class).value());
    }

    @Test
    void mockWebhookRouteIsExplicitAndPaymentWriteProtected() throws Exception {
        var route = PaymentController.class.getDeclaredMethod(
                "simulateSandboxWebhookSuccess", UUID.class, String.class, SandboxWebhookRequest.class);

        assertEquals("/webhook/mock-success", route.getAnnotation(PostMapping.class).value()[0]);
        assertEquals("hasAuthority('payment:write')", route.getAnnotation(
                org.springframework.security.access.prepost.PreAuthorize.class).value());
    }

    @Test
    void createdInvoiceEventIncludesExactAmountAndCurrency() {
        Fixture fixture = new Fixture();
        BigDecimal amount = new BigDecimal("123456789012345.1234");
        when(fixture.invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice invoice = invocation.getArgument(0);
            invoice.setId(UUID.randomUUID());
            return invoice;
        });

        fixture.service.createInvoice(fixture.tenantId, UUID.randomUUID(), amount, "VND", "trace-1");

        verify(fixture.outboxHelper).saveEvent(eq("payment.events"), eq("invoice.created"), eq("payment-service"),
                eq(fixture.tenantId), eq("trace-1"), argThat(data ->
                        "123456789012345.1234".equals(data.get("amount"))
                                && "VND".equals(data.get("currency"))));
    }

    @Test
    void rejectsAmountThatDoesNotMatchInvoiceBeforeProviderCall() {
        Fixture fixture = new Fixture();
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(fixture.invoiceId, fixture.tenantId))
                .thenReturn(Optional.of(fixture.pendingInvoice()));

        assertThrows(InvalidStateException.class, () -> fixture.service.processPayment(
                fixture.tenantId, fixture.invoiceId, new BigDecimal("99.99"), "CARD", "ref-1", "trace-1"));

        verify(fixture.paymentGateway, never()).authorize(any());
        verify(fixture.transactionRepository, never()).save(any());
    }

    @Test
    void persistsPaidStateOnlyAfterProviderAuthorization() {
        Fixture fixture = new Fixture();
        Invoice invoice = fixture.pendingInvoice();
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(fixture.invoiceId, fixture.tenantId))
                .thenReturn(Optional.of(invoice));
        when(fixture.paymentGateway.authorize(any()))
                .thenReturn(new PaymentAuthorizationResult(true, "provider-ref-1", "approved"));
        when(fixture.transactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PaymentTransaction result = fixture.service.processPayment(
                fixture.tenantId, fixture.invoiceId, new BigDecimal("100.00"), "CARD", "ref-1", "trace-1");

        assertEquals("SUCCESS", result.getStatus());
        assertEquals("PAID", invoice.getStatus());
        ArgumentCaptor<PaymentAuthorizationRequest> request = ArgumentCaptor.forClass(PaymentAuthorizationRequest.class);
        verify(fixture.paymentGateway).authorize(request.capture());
        assertEquals(new BigDecimal("100.00"), request.getValue().amount());
        verify(fixture.outboxHelper).saveEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void providerDeclinePersistsFailureAndPublishesSagaEventBeforeReturningPaymentError() {
        Fixture fixture = new Fixture();
        Invoice invoice = fixture.pendingInvoice();
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(fixture.invoiceId, fixture.tenantId))
                .thenReturn(Optional.of(invoice));
        when(fixture.paymentGateway.authorize(any()))
                .thenReturn(new PaymentAuthorizationResult(false, null, "declined"));
        when(fixture.transactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertThrows(PaymentDeclinedException.class, () -> fixture.service.processPayment(
                fixture.tenantId, fixture.invoiceId, new BigDecimal("100.00"), "CARD", "ref-declined", "trace-1"));

        assertEquals("PAYMENT_FAILED", invoice.getStatus());
        verify(fixture.transactionRepository).save(argThat(tx -> "FAILED".equals(tx.getStatus())
                && "ref-declined".equals(tx.getReferenceNo())));
        verify(fixture.invoiceRepository).save(invoice);
        verify(fixture.outboxHelper).saveEvent(eq("payment.events"), eq("payment.failed"), eq("payment-service"),
                eq(fixture.tenantId), eq("trace-1"), argThat(data -> "PAYMENT_DECLINED".equals(data.get("reason"))));
    }

    @Test
    void orderCancellationMarksOnlyPendingInvoiceCancelled() {
        Fixture fixture = new Fixture();
        Invoice invoice = fixture.pendingInvoice();
        when(fixture.invoiceRepository.findByOrderIdAndTenantIdForUpdate(invoice.getOrderId(), fixture.tenantId))
                .thenReturn(Optional.of(invoice));

        fixture.service.handleOrderCancelled(fixture.tenantId, invoice.getOrderId());

        assertEquals("CANCELLED", invoice.getStatus());
        verify(fixture.invoiceRepository).save(invoice);
    }

    @Test
    void orderCancellationAfterCaptureRefundsPaymentAndMarksInvoiceRefunded() {
        Fixture fixture = new Fixture();
        Invoice invoice = fixture.pendingInvoice();
        invoice.setStatus("PAID");
        PaymentTransaction transaction = fixture.completedTransaction();
        when(fixture.invoiceRepository.findByOrderIdAndTenantIdForUpdate(invoice.getOrderId(), fixture.tenantId))
                .thenReturn(Optional.of(invoice));
        when(fixture.transactionRepository.findSuccessfulByInvoiceAndTenantForUpdate(invoice.getId(), fixture.tenantId))
                .thenReturn(Optional.of(transaction));
        when(fixture.paymentGateway.refund(any()))
                .thenReturn(new PaymentAuthorizationResult(true, "provider-refund-late", "approved"));

        fixture.service.handleOrderCancelled(fixture.tenantId, invoice.getOrderId());

        assertEquals("REFUNDED", transaction.getStatus());
        assertEquals("REFUNDED", invoice.getStatus());
        verify(fixture.paymentGateway).refund(any());
        verify(fixture.outboxHelper).saveEvent(eq("payment.events"), eq("payment.refunded"), eq("payment-service"),
                eq(fixture.tenantId), isNull(), anyMap());
    }

    @Test
    void exactReplayReturnsExistingTransactionWithoutCallingProviderAgain() {
        Fixture fixture = new Fixture();
        PaymentTransaction existing = PaymentTransaction.builder()
                .id(UUID.randomUUID())
                .tenantId(fixture.tenantId)
                .invoiceId(fixture.invoiceId)
                .amount(new BigDecimal("100.00"))
                .paymentMethod("CARD")
                .referenceNo("ref-1")
                .status("SUCCESS")
                .build();
        when(fixture.transactionRepository.findByReferenceNo("ref-1")).thenReturn(Optional.of(existing));

        PaymentTransaction result = fixture.service.processPayment(
                fixture.tenantId, fixture.invoiceId, new BigDecimal("100.00"), "CARD", "ref-1", "trace-2");

        assertSame(existing, result);
        verify(fixture.paymentGateway, never()).authorize(any());
        verify(fixture.invoiceRepository, never()).findByIdAndTenantIdForUpdate(any(), any());
    }

    @Test
    void refusesSandboxCreateWhenSandboxAdapterIsDisabled() {
        Fixture fixture = new Fixture();

        assertThrows(PaymentGatewayUnavailableException.class, () -> fixture.service.createSandboxPayment(
                fixture.tenantId, fixture.invoiceId, "request-1", "trace-1"));

        verify(fixture.invoiceRepository, never()).findByIdAndTenantIdForUpdate(any(), any());
    }

    @Test
    void sandboxCreateUsesInvoiceAmountAndStableIdempotencyReference() {
        Fixture fixture = new Fixture();
        Invoice invoice = fixture.pendingInvoice();
        when(fixture.paymentGateway.isSandbox()).thenReturn(true);
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(fixture.invoiceId, fixture.tenantId))
                .thenReturn(Optional.of(invoice));
        when(fixture.paymentGateway.createIntent(any()))
                .thenReturn(new PaymentAuthorizationResult(true, "sandbox-ref", "approved"));
        when(fixture.transactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PaymentTransaction result = fixture.service.createSandboxPayment(
                fixture.tenantId, fixture.invoiceId, "request-1", "trace-1");

        assertEquals(new BigDecimal("100.00"), result.getAmount());
        assertEquals("sandbox:request-1", result.getReferenceNo());
        assertEquals("PENDING", result.getStatus());
        assertEquals("PENDING_PAYMENT", invoice.getStatus());
        ArgumentCaptor<PaymentAuthorizationRequest> request = ArgumentCaptor.forClass(PaymentAuthorizationRequest.class);
        verify(fixture.paymentGateway).createIntent(request.capture());
        verify(fixture.paymentGateway, never()).authorize(any());
        assertEquals("SANDBOX", request.getValue().method());
    }

    @Test
    void rejectsPartialRefundBeforeProviderCall() {
        Fixture fixture = new Fixture();
        PaymentTransaction transaction = fixture.completedTransaction();
        Invoice invoice = fixture.pendingInvoice();
        invoice.setStatus("PAID");
        when(fixture.transactionRepository.findByIdAndTenantId(transaction.getId(), fixture.tenantId))
                .thenReturn(Optional.of(transaction));
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(transaction.getInvoiceId(), fixture.tenantId))
                .thenReturn(Optional.of(invoice));
        when(fixture.transactionRepository.findByIdAndTenantIdForUpdate(transaction.getId(), fixture.tenantId))
                .thenReturn(Optional.of(transaction));

        assertThrows(InvalidStateException.class, () -> fixture.service.refundPayment(
                fixture.tenantId, transaction.getId(), new BigDecimal("50.00")));

        verify(fixture.paymentGateway, never()).refund(any());
        assertEquals("SUCCESS", transaction.getStatus());
    }

    @Test
    void refundRequiresProviderAuthorizationAndUsesProviderReference() {
        Fixture fixture = new Fixture();
        PaymentTransaction transaction = fixture.completedTransaction();
        Invoice invoice = fixture.pendingInvoice();
        invoice.setStatus("PAID");
        when(fixture.transactionRepository.findByIdAndTenantId(transaction.getId(), fixture.tenantId))
                .thenReturn(Optional.of(transaction));
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(transaction.getInvoiceId(), fixture.tenantId))
                .thenReturn(Optional.of(invoice));
        when(fixture.transactionRepository.findByIdAndTenantIdForUpdate(transaction.getId(), fixture.tenantId))
                .thenReturn(Optional.of(transaction));
        when(fixture.paymentGateway.refund(any()))
                .thenReturn(new PaymentAuthorizationResult(true, "provider-refund-1", "approved"));

        var result = fixture.service.refundPayment(
                fixture.tenantId, transaction.getId(), new BigDecimal("100.00"));

        assertEquals("provider-refund-1", result.get("refundId"));
        assertEquals("REFUNDED", transaction.getStatus());
        assertEquals("REFUNDED", invoice.getStatus());
        verify(fixture.paymentGateway).refund(any());
        verify(fixture.outboxHelper).saveEvent(any(), any(), any(), any(), any(), any());
    }

    private static final class Fixture {
        private final UUID tenantId = UUID.randomUUID();
        private final UUID invoiceId = UUID.randomUUID();
        private final InvoiceRepository invoiceRepository = mock(InvoiceRepository.class);
        private final PaymentTransactionRepository transactionRepository = mock(PaymentTransactionRepository.class);
        private final OutboxHelper outboxHelper = mock(OutboxHelper.class);
        private final PaymentGateway paymentGateway = mock(PaymentGateway.class);
        private final SubscriptionRepository subscriptionRepository = mock(SubscriptionRepository.class);
        private final PaymentService service = new PaymentService(
                invoiceRepository, transactionRepository, outboxHelper, paymentGateway, subscriptionRepository);

        private Invoice pendingInvoice() {
            return Invoice.builder()
                    .id(invoiceId)
                    .tenantId(tenantId)
                    .orderId(UUID.randomUUID())
                    .amount(new BigDecimal("100.00"))
                    .currency("USD")
                    .status("PENDING_PAYMENT")
                    .build();
        }

        private PaymentTransaction completedTransaction() {
            return PaymentTransaction.builder()
                    .id(UUID.randomUUID())
                    .tenantId(tenantId)
                    .invoiceId(invoiceId)
                    .amount(new BigDecimal("100.00"))
                    .paymentMethod("CARD")
                    .referenceNo("payment-ref")
                    .status("SUCCESS")
                    .build();
        }
    }
}
