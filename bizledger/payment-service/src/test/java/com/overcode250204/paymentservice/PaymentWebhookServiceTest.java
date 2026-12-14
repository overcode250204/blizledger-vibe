package com.overcode250204.paymentservice;

import com.overcode250204.paymentservice.entity.Invoice;
import com.overcode250204.paymentservice.entity.PaymentTransaction;
import com.overcode250204.paymentservice.exception.InvalidPaymentWebhookSignatureException;
import com.overcode250204.paymentservice.gateway.PaymentGateway;
import com.overcode250204.paymentservice.outbox.OutboxHelper;
import com.overcode250204.paymentservice.repository.InvoiceRepository;
import com.overcode250204.paymentservice.repository.PaymentTransactionRepository;
import com.overcode250204.paymentservice.security.PaymentWebhookSigner;
import com.overcode250204.paymentservice.service.impl.PaymentWebhookService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentWebhookServiceTest {

    private static final String WEBHOOK_SECRET = "test-only-sandbox-webhook-secret-32-bytes-minimum";

    @Test
    void signedSandboxSuccessMarksInvoicePaidAndDuplicateDeliveryIsIgnored() {
        Fixture fixture = new Fixture();
        when(fixture.paymentGateway.isSandbox()).thenReturn(true);
        when(fixture.transactionRepository.findByReferenceNoForUpdate("sandbox:request-42"))
                .thenReturn(Optional.of(fixture.transaction));
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(
                fixture.invoice.getId(), fixture.tenantId)).thenReturn(Optional.of(fixture.invoice));

        var first = fixture.service.simulateSandboxSuccess(fixture.tenantId, "request-42", "trace-1");
        var replay = fixture.service.simulateSandboxSuccess(fixture.tenantId, "request-42", "trace-2");

        assertEquals("succeeded", first.status());
        assertEquals("duplicate_ignored", replay.status());
        assertEquals("SUCCESS", fixture.transaction.getStatus());
        assertEquals("PAID", fixture.invoice.getStatus());
        verify(fixture.transactionRepository, times(1)).save(fixture.transaction);
        verify(fixture.invoiceRepository, times(1)).save(fixture.invoice);
        verify(fixture.outboxHelper, times(1)).saveEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void rejectsTransactionFromAnotherTenantWithoutChangingPaymentState() {
        Fixture fixture = new Fixture();
        when(fixture.paymentGateway.isSandbox()).thenReturn(true);
        when(fixture.transactionRepository.findByReferenceNoForUpdate("sandbox:request-42"))
                .thenReturn(Optional.of(fixture.transaction));

        assertThrows(InvalidPaymentWebhookSignatureException.class,
                () -> fixture.service.simulateSandboxSuccess(UUID.randomUUID(), "request-42", "trace-1"));

        assertEquals("PENDING", fixture.transaction.getStatus());
        verify(fixture.invoiceRepository, never()).findByIdAndTenantIdForUpdate(any(), any());
        verify(fixture.outboxHelper, never()).saveEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void signedSandboxFailureMarksInvoiceAndTransactionFailedAndDuplicateIsIgnored() {
        Fixture fixture = new Fixture();
        when(fixture.paymentGateway.isSandbox()).thenReturn(true);
        when(fixture.transactionRepository.findByReferenceNoForUpdate("sandbox:request-42"))
                .thenReturn(Optional.of(fixture.transaction));
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(
                fixture.invoice.getId(), fixture.tenantId)).thenReturn(Optional.of(fixture.invoice));

        var first = fixture.service.simulateSandboxFailure(fixture.tenantId, "request-42", "trace-1");
        var replay = fixture.service.simulateSandboxFailure(fixture.tenantId, "request-42", "trace-2");

        assertEquals("failed", first.status());
        assertEquals("duplicate_ignored", replay.status());
        assertEquals("FAILED", fixture.transaction.getStatus());
        assertEquals("PAYMENT_FAILED", fixture.invoice.getStatus());
        verify(fixture.transactionRepository, times(1)).save(fixture.transaction);
        verify(fixture.invoiceRepository, times(1)).save(fixture.invoice);
        verify(fixture.outboxHelper).saveEvent(eq("payment.events"), eq("payment.failed"), eq("payment-service"),
                eq(fixture.tenantId), eq("trace-1"), anyMap());
    }

    @Test
    void lateSignedSuccessIsRecordedForCompensationAfterInvoiceCancellation() {
        Fixture fixture = new Fixture();
        fixture.invoice.setStatus("CANCELLED");
        when(fixture.paymentGateway.isSandbox()).thenReturn(true);
        when(fixture.transactionRepository.findByReferenceNoForUpdate("sandbox:request-42"))
                .thenReturn(Optional.of(fixture.transaction));
        when(fixture.invoiceRepository.findByIdAndTenantIdForUpdate(
                fixture.invoice.getId(), fixture.tenantId)).thenReturn(Optional.of(fixture.invoice));

        var response = fixture.service.simulateSandboxSuccess(fixture.tenantId, "request-42", "trace-late");

        assertEquals("succeeded", response.status());
        assertEquals("SUCCESS", fixture.transaction.getStatus());
        assertEquals("PAID", fixture.invoice.getStatus());
        verify(fixture.outboxHelper).saveEvent(eq("payment.events"), eq("payment.succeeded"), eq("payment-service"),
                eq(fixture.tenantId), eq("trace-late"), anyMap());
    }

    private static final class Fixture {
        private final UUID tenantId = UUID.randomUUID();
        private final Invoice invoice = Invoice.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .orderId(UUID.randomUUID())
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .status("PENDING_PAYMENT")
                .build();
        private final PaymentTransaction transaction = PaymentTransaction.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .invoiceId(invoice.getId())
                .amount(new BigDecimal("100.00"))
                .paymentMethod("SANDBOX")
                .referenceNo("sandbox:request-42")
                .status("PENDING")
                .build();
        private final PaymentTransactionRepository transactionRepository = mock(PaymentTransactionRepository.class);
        private final InvoiceRepository invoiceRepository = mock(InvoiceRepository.class);
        private final OutboxHelper outboxHelper = mock(OutboxHelper.class);
        private final PaymentGateway paymentGateway = mock(PaymentGateway.class);
        private final PaymentWebhookService service = new PaymentWebhookService(
                transactionRepository,
                invoiceRepository,
                outboxHelper,
                paymentGateway,
                new PaymentWebhookSigner(WEBHOOK_SECRET));
    }
}
