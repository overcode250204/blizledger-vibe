package com.overcode250204.paymentservice;

import com.overcode250204.paymentservice.entity.Invoice;
import com.overcode250204.paymentservice.entity.PaymentTransaction;
import com.overcode250204.paymentservice.exception.PaymentDeclinedException;
import com.overcode250204.paymentservice.gateway.PaymentAuthorizationRequest;
import com.overcode250204.paymentservice.gateway.PaymentAuthorizationResult;
import com.overcode250204.paymentservice.gateway.PaymentGateway;
import com.overcode250204.paymentservice.repository.InvoiceRepository;
import com.overcode250204.paymentservice.repository.PaymentTransactionRepository;
import com.overcode250204.paymentservice.outbox.OutboxEventRepository;
import com.overcode250204.paymentservice.service.impl.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class PaymentDeclineTransactionIntegrationTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private InvoiceRepository invoiceRepository;

    @Autowired
    private PaymentTransactionRepository transactionRepository;

    @Autowired
    private OutboxEventRepository outboxRepository;

    @MockitoBean
    private PaymentGateway paymentGateway;

    @Test
    void declinedPaymentCommitsFailedTransactionInvoiceStateAndOutboxBeforeReturningError() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = Invoice.builder()
                .id(invoiceId)
                .tenantId(tenantId)
                .orderId(orderId)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .status("PENDING_PAYMENT")
                .build();
        invoiceRepository.saveAndFlush(invoice);
        when(paymentGateway.authorize(any(PaymentAuthorizationRequest.class)))
                .thenReturn(new PaymentAuthorizationResult(false, null, "declined"));

        assertThrows(PaymentDeclinedException.class, () -> paymentService.processPayment(
                tenantId, invoiceId, new BigDecimal("100.00"), "CARD", "decline-" + UUID.randomUUID(), "trace-test"));

        assertEquals("PAYMENT_FAILED", invoiceRepository.findByIdAndTenantId(invoiceId, tenantId)
                .orElseThrow().getStatus());
        assertEquals("FAILED", transactionRepository.findAll().stream()
                .filter(transaction -> transaction.getInvoiceId().equals(invoiceId))
                .findFirst().orElseThrow().getStatus());
        assertEquals(1, outboxRepository.findAll().stream()
                .filter(event -> "payment.failed".equals(event.getEventType()))
                .filter(event -> event.getPayload().contains(orderId.toString()))
                .count());
    }

    @Test
    void cancellationRacingSuccessfulCaptureWaitsAndRefundsExactlyOnce() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = Invoice.builder()
                .id(invoiceId)
                .tenantId(tenantId)
                .orderId(orderId)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .status("PENDING_PAYMENT")
                .build();
        invoiceRepository.saveAndFlush(invoice);

        CountDownLatch authorizationStarted = new CountDownLatch(1);
        CountDownLatch allowAuthorizationToFinish = new CountDownLatch(1);
        CountDownLatch cancellationStarted = new CountDownLatch(1);
        String referenceNo = "capture-race-" + UUID.randomUUID();
        when(paymentGateway.authorize(any(PaymentAuthorizationRequest.class))).thenAnswer(invocation -> {
            authorizationStarted.countDown();
            if (!allowAuthorizationToFinish.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to complete the test authorization");
            }
            return new PaymentAuthorizationResult(true, "provider-capture-race", "approved");
        });
        when(paymentGateway.refund(any()))
                .thenReturn(new PaymentAuthorizationResult(true, "provider-refund-race", "approved"));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            var payment = executor.submit(() -> paymentService.processPayment(
                    tenantId, invoiceId, new BigDecimal("100.00"), "CARD", referenceNo, "trace-race"));
            assertTrue(authorizationStarted.await(5, TimeUnit.SECONDS), "payment authorization should start");

            var cancellation = executor.submit(() -> {
                cancellationStarted.countDown();
                paymentService.handleOrderCancelled(tenantId, orderId);
            });
            assertTrue(cancellationStarted.await(5, TimeUnit.SECONDS), "cancellation should contend with capture");
            allowAuthorizationToFinish.countDown();

            payment.get(10, TimeUnit.SECONDS);
            cancellation.get(10, TimeUnit.SECONDS);

            assertEquals("REFUNDED", invoiceRepository.findByIdAndTenantId(invoiceId, tenantId)
                    .orElseThrow().getStatus());
            var invoiceTransactions = transactionRepository.findAll().stream()
                    .filter(transaction -> transaction.getInvoiceId().equals(invoiceId)).toList();
            assertEquals(1, invoiceTransactions.size());
            assertEquals("REFUNDED", invoiceTransactions.getFirst().getStatus());
            verify(paymentGateway, times(1)).authorize(any(PaymentAuthorizationRequest.class));
            verify(paymentGateway, times(1)).refund(any());
            assertEquals(1, outboxRepository.findAll().stream()
                    .filter(event -> "payment.succeeded".equals(event.getEventType()))
                    .filter(event -> event.getPayload().contains(orderId.toString()))
                    .count());
            assertEquals(1, outboxRepository.findAll().stream()
                    .filter(event -> "payment.refunded".equals(event.getEventType()))
                    .filter(event -> event.getPayload().contains(invoiceId.toString()))
                    .count());
        } finally {
            allowAuthorizationToFinish.countDown();
            executor.shutdownNow();
        }
    }
}
