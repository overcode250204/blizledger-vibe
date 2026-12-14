package com.overcode250204.paymentservice;

import com.overcode250204.paymentservice.controller.InvoiceController;
import com.overcode250204.paymentservice.entity.Invoice;
import com.overcode250204.paymentservice.service.IPaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import com.overcode250204.common.web.ApiResponse;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InvoiceControllerTest {

    @Test
    void invoiceRoutesMatchBaselineAndUseTenantScopedService() throws Exception {
        IPaymentService paymentService = mock(IPaymentService.class);
        InvoiceController controller = new InvoiceController(paymentService);
        UUID tenantId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = Invoice.builder().id(invoiceId).tenantId(tenantId).build();
        when(paymentService.getInvoices(tenantId)).thenReturn(List.of(invoice));
        when(paymentService.getInvoice(tenantId, invoiceId)).thenReturn(invoice);

        ResponseEntity<ApiResponse<List<Invoice>>> listResponse = controller.getInvoices(tenantId);
        ResponseEntity<ApiResponse<Invoice>> detailResponse = controller.getInvoice(tenantId, invoiceId);

        assertEquals("/api/v1/invoices", InvoiceController.class.getAnnotation(RequestMapping.class).value()[0]);
        assertEquals(0, InvoiceController.class.getDeclaredMethod("getInvoices", UUID.class)
                .getAnnotation(GetMapping.class).value().length);
        assertEquals("/{invoiceId}", InvoiceController.class.getDeclaredMethod("getInvoice", UUID.class, UUID.class)
                .getAnnotation(GetMapping.class).value()[0]);
        assertSame(invoice, detailResponse.getBody().data());
        assertEquals(200, listResponse.getStatusCode().value());
        assertEquals(200, detailResponse.getStatusCode().value());
        verify(paymentService).getInvoices(tenantId);
        verify(paymentService).getInvoice(tenantId, invoiceId);
    }
}
