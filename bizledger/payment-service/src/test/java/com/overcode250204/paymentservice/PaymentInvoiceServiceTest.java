package com.overcode250204.paymentservice;

import com.overcode250204.paymentservice.entity.Invoice;
import com.overcode250204.paymentservice.exception.InvoiceNotFoundException;
import com.overcode250204.paymentservice.outbox.OutboxHelper;
import com.overcode250204.paymentservice.repository.InvoiceRepository;
import com.overcode250204.paymentservice.repository.PaymentTransactionRepository;
import com.overcode250204.paymentservice.repository.SubscriptionRepository;
import com.overcode250204.paymentservice.service.impl.PaymentService;
import com.overcode250204.paymentservice.gateway.PaymentGateway;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentInvoiceServiceTest {

    @Test
    void getInvoiceQueriesByInvoiceAndTenant() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentService service = new PaymentService(
                invoices,
                mock(PaymentTransactionRepository.class),
                mock(OutboxHelper.class),
                mock(PaymentGateway.class),
                mock(SubscriptionRepository.class));
        UUID tenantId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = Invoice.builder().id(invoiceId).tenantId(tenantId).build();
        when(invoices.findByIdAndTenantId(invoiceId, tenantId)).thenReturn(Optional.of(invoice));

        assertSame(invoice, service.getInvoice(tenantId, invoiceId));
        verify(invoices).findByIdAndTenantId(invoiceId, tenantId);
    }

    @Test
    void getInvoiceReturnsNotFoundForAnInvoiceOutsideTenant() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentService service = new PaymentService(
                invoices,
                mock(PaymentTransactionRepository.class),
                mock(OutboxHelper.class),
                mock(PaymentGateway.class),
                mock(SubscriptionRepository.class));
        UUID tenantId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        when(invoices.findByIdAndTenantId(invoiceId, tenantId)).thenReturn(Optional.empty());

        assertThrows(InvoiceNotFoundException.class, () -> service.getInvoice(tenantId, invoiceId));
        verify(invoices).findByIdAndTenantId(invoiceId, tenantId);
    }
}
