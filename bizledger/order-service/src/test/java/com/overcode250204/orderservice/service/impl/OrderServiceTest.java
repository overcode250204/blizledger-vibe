package com.overcode250204.orderservice.service.impl;

import com.overcode250204.orderservice.entity.Order;
import com.overcode250204.orderservice.entity.OrderItem;
import com.overcode250204.orderservice.exception.InvalidOrderStatusException;
import com.overcode250204.orderservice.exception.OrderNotFoundException;
import com.overcode250204.orderservice.outbox.OutboxHelper;
import com.overcode250204.orderservice.repository.OrderRepository;
import com.overcode250204.orderservice.repository.OrderStatusHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderStatusHistoryRepository historyRepository;
    @Mock
    private OutboxHelper outboxHelper;

    private OrderService service;

    @BeforeEach
    void setUp() {
        service = new OrderService(orderRepository, historyRepository, outboxHelper);
    }

    @Test
    void managerApprovalWaitsForInventoryEventInsteadOfAssumingReservationSucceeded() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Order order = pendingOrder(tenantId, orderId, productId);
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.approveOrder(tenantId, orderId);

        assertEquals("APPROVED_PENDING_INVENTORY", response.status());
        assertEquals("APPROVED_PENDING_INVENTORY", order.getStatus());
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(outboxHelper).saveEvent(eq("order.events"), eq("order.manager_approved"), eq("order-service"),
                eq(tenantId), payload.capture());
        assertEquals(orderId.toString(), payload.getValue().get("orderId"));
        assertEquals(tenantId.toString(), payload.getValue().get("tenantId"));
        assertEquals(List.of(Map.of("productId", productId.toString(), "quantity", 2)),
                payload.getValue().get("items"));
    }

    @Test
    void managerApprovalRejectsOrdersOutsidePendingApproval() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(tenantId, orderId, UUID.randomUUID());
        order.setStatus("PAID");
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.of(order));

        assertThrows(InvalidOrderStatusException.class, () -> service.approveOrder(tenantId, orderId));
        verify(orderRepository, never()).save(any(Order.class));
        verifyNoInteractions(outboxHelper, historyRepository);
    }

    @Test
    void inventoryReservationPublishesExactOrderTotalAndCurrency() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(tenantId, orderId, UUID.randomUUID());
        order.setStatus("APPROVED_PENDING_INVENTORY");
        order.setTotalAmount(new BigDecimal("123456789012345.1234"));
        order.setCurrency("VND");
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.handleInventoryReserved(tenantId, orderId);

        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(outboxHelper).saveEvent(eq("order.events"), eq("order.approved"), eq("order-service"),
                eq(tenantId), payload.capture());
        assertEquals("123456789012345.1234", payload.getValue().get("totalAmount"));
        assertEquals("VND", payload.getValue().get("currency"));
    }

    @Test
    void paymentSuccessLookupIsTenantScoped() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order orderOwnedByAnotherTenant = pendingOrder(UUID.randomUUID(), orderId, UUID.randomUUID());
        orderOwnedByAnotherTenant.setStatus("APPROVED");
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.empty());

        assertThrows(OrderNotFoundException.class, () -> service.handlePaymentSucceeded(tenantId, orderId));

        verify(orderRepository).findByIdAndTenantId(orderId, tenantId);
        verify(orderRepository, never()).findById(orderId);
        verify(orderRepository, never()).save(any(Order.class));
        verifyNoInteractions(outboxHelper, historyRepository);
    }

    @Test
    void paymentSuccessTransitionsOnlyTheTenantOwnedApprovedOrder() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(tenantId, orderId, UUID.randomUUID());
        order.setStatus("APPROVED");
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.handlePaymentSucceeded(tenantId, orderId);

        assertEquals("PAID", order.getStatus());
        verify(outboxHelper).saveEvent(eq("order.events"), eq("order.payment_succeeded"), eq("order-service"),
                eq(tenantId), argThat(data -> orderId.toString().equals(data.get("orderId"))));
    }

    @Test
    void latePaymentSuccessForCancelledOrderRequestsRefundWithoutReopeningOrder() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(tenantId, orderId, UUID.randomUUID());
        order.setStatus("CANCELLED");
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.of(order));

        service.handlePaymentSucceeded(tenantId, orderId);

        assertEquals("CANCELLED", order.getStatus());
        verify(orderRepository, never()).save(any(Order.class));
        verify(outboxHelper).saveEvent(eq("order.events"), eq("order.payment_refund_requested"),
                eq("order-service"), eq(tenantId), argThat(data -> orderId.toString().equals(data.get("orderId"))));
    }

    @Test
    void expiredInventoryReservationCancelsOnlyAnUnpaidTenantOrder() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(tenantId, orderId, UUID.randomUUID());
        order.setStatus("APPROVED");
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.handleInventoryReservationExpired(tenantId, orderId);

        assertEquals("CANCELLED", order.getStatus());
        verify(outboxHelper).saveEvent(eq("order.events"), eq("order.cancelled"), eq("order-service"),
                eq(tenantId), argThat(data -> orderId.toString().equals(data.get("orderId"))));
    }

    @Test
    void paymentDeclineMarksOrderFailedAndRequestsInventoryRelease() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(tenantId, orderId, UUID.randomUUID());
        order.setStatus("APPROVED");
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.handlePaymentFailed(tenantId, orderId, "PAYMENT_DECLINED");

        assertEquals("PAYMENT_FAILED", order.getStatus());
        verify(outboxHelper).saveEvent(eq("order.events"), eq("order.cancelled"), eq("order-service"),
                eq(tenantId), argThat(data -> orderId.toString().equals(data.get("orderId"))));
    }

    @Test
    void paidOrderCannotBeCancelledWithoutRefundCompensation() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(tenantId, orderId, UUID.randomUUID());
        order.setStatus("PAID");
        when(orderRepository.findByIdAndTenantId(orderId, tenantId)).thenReturn(Optional.of(order));

        assertThrows(InvalidOrderStatusException.class, () -> service.cancelOrder(tenantId, orderId));

        verify(orderRepository, never()).save(any(Order.class));
        verifyNoInteractions(outboxHelper, historyRepository);
    }

    private Order pendingOrder(UUID tenantId, UUID orderId, UUID productId) {
        Order order = Order.builder()
                .id(orderId)
                .tenantId(tenantId)
                .customerId(UUID.randomUUID())
                .currency("USD")
                .totalAmount(new BigDecimal("40.00"))
                .status("PENDING_APPROVAL")
                .build();
        order.addItem(OrderItem.builder()
                .productId(productId)
                .sku("SKU-001")
                .name("Test product")
                .quantity(2)
                .unitPrice(new BigDecimal("20.00"))
                .build());
        return order;
    }
}
