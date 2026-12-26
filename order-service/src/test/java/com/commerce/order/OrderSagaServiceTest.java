package com.commerce.order;

import com.commerce.order.client.InventoryClient;
import com.commerce.order.client.PaymentClient;
import com.commerce.order.client.ProductClient;
import com.commerce.order.domain.OrderEntity;
import com.commerce.order.domain.OrderStatus;
import com.commerce.order.dto.CreateOrderRequest;
import com.commerce.order.dto.OrderResponse;
import com.commerce.order.repository.OrderRepository;
import com.commerce.order.service.OrderPersistenceService;
import com.commerce.order.service.OrderSagaService;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderSagaServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OrderPersistenceService persistenceService;
    @Mock private ProductClient productClient;
    @Mock private InventoryClient inventoryClient;
    @Mock private PaymentClient paymentClient;

    private OrderSagaService sagaService;

    @BeforeEach
    void setUp() {
        sagaService = new OrderSagaService(
                orderRepository, persistenceService, productClient, inventoryClient, paymentClient
        );
    }

    @Test
    void happyPathConfirmsOrderAndInventory() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        OrderEntity created = new OrderEntity(orderId, userId, 1L, 2, new BigDecimal("1999.00"), "idem-1");
        OrderEntity confirmed = new OrderEntity(orderId, userId, 1L, 2, new BigDecimal("1999.00"), "idem-1");
        confirmed.transitionTo(OrderStatus.CONFIRMED, null);

        when(orderRepository.findByIdempotencyKey("idem-1")).thenReturn(Optional.empty());
        when(productClient.getProduct(1L)).thenReturn(new ProductClient.ProductDto(1L, "Wireless Headphones Pro", new BigDecimal("1999.00")));
        when(persistenceService.createOrder(eq(userId), eq(1L), eq(2), any(), eq("idem-1"))).thenReturn(created);
        when(persistenceService.transition(eq(orderId), eq(OrderStatus.STOCK_RESERVED), any(), any())).thenReturn(created);
        when(persistenceService.transition(eq(orderId), eq(OrderStatus.PAYMENT_PENDING), any(), any())).thenReturn(created);
        when(paymentClient.processPayment(any())).thenReturn(
                new PaymentClient.PaymentDto(UUID.randomUUID(), orderId, new BigDecimal("3998.00"), "SUCCEEDED", null)
        );
        when(persistenceService.transition(eq(orderId), eq(OrderStatus.CONFIRMED), any(), eq("OrderConfirmed"))).thenReturn(confirmed);

        OrderResponse response = sagaService.placeOrder(userId, "idem-1", new CreateOrderRequest(1L, 2, "SUCCESS"));

        assertEquals(OrderStatus.CONFIRMED, response.status());
        verify(inventoryClient).confirm(any());
    }

    @Test
    void paymentFailureTriggersInventoryCompensation() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        OrderEntity created = new OrderEntity(orderId, userId, 1L, 1, new BigDecimal("1999.00"), "idem-2");
        OrderEntity cancelled = new OrderEntity(orderId, userId, 1L, 1, new BigDecimal("1999.00"), "idem-2");
        cancelled.transitionTo(OrderStatus.CANCELLED, "Card declined");

        when(orderRepository.findByIdempotencyKey("idem-2")).thenReturn(Optional.empty());
        when(productClient.getProduct(1L)).thenReturn(new ProductClient.ProductDto(1L, "Wireless Headphones Pro", new BigDecimal("1999.00")));
        when(persistenceService.createOrder(eq(userId), eq(1L), eq(1), any(), eq("idem-2"))).thenReturn(created);
        when(persistenceService.transition(eq(orderId), eq(OrderStatus.STOCK_RESERVED), any(), any())).thenReturn(created);
        when(persistenceService.transition(eq(orderId), eq(OrderStatus.PAYMENT_PENDING), any(), any())).thenReturn(created);
        when(paymentClient.processPayment(any())).thenReturn(
                new PaymentClient.PaymentDto(UUID.randomUUID(), orderId, new BigDecimal("1999.00"), "FAILED", "Card declined")
        );
        when(persistenceService.transition(eq(orderId), eq(OrderStatus.CANCELLED), any(), eq("OrderCancelled"))).thenReturn(cancelled);

        OrderResponse response = sagaService.placeOrder(userId, "idem-2", new CreateOrderRequest(1L, 1, "FAIL"));

        assertEquals(OrderStatus.CANCELLED, response.status());
        verify(inventoryClient).release(any());
        verify(inventoryClient, never()).confirm(any());
    }

    @Test
    void duplicateIdempotencyKeyReturnsExistingOrder() {
        UUID userId = UUID.randomUUID();
        OrderEntity existing = new OrderEntity(UUID.randomUUID(), userId, 1L, 1, new BigDecimal("1999.00"), "idem-dup");
        existing.transitionTo(OrderStatus.CONFIRMED, null);
        when(orderRepository.findByIdempotencyKey("idem-dup")).thenReturn(Optional.of(existing));

        OrderResponse response = sagaService.placeOrder(userId, "idem-dup", new CreateOrderRequest(1L, 1, "SUCCESS"));

        assertEquals(existing.getId(), response.orderId());
        verifyNoInteractions(productClient, inventoryClient, paymentClient);
    }

    @Test
    void insufficientStockCancelsOrder() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        OrderEntity created = new OrderEntity(orderId, userId, 1L, 500, new BigDecimal("1999.00"), "idem-oos");
        OrderEntity cancelled = new OrderEntity(orderId, userId, 1L, 500, new BigDecimal("1999.00"), "idem-oos");
        cancelled.transitionTo(OrderStatus.CANCELLED, "Insufficient stock");

        when(orderRepository.findByIdempotencyKey("idem-oos")).thenReturn(Optional.empty());
        when(productClient.getProduct(1L)).thenReturn(new ProductClient.ProductDto(1L, "Wireless Headphones Pro", new BigDecimal("1999.00")));
        when(persistenceService.createOrder(eq(userId), eq(1L), eq(500), any(), eq("idem-oos"))).thenReturn(created);
        Request req = Request.create(Request.HttpMethod.POST, "/internal/inventory/reserve", Map.of(), null, StandardCharsets.UTF_8, null);
        doThrow(new FeignException.Conflict("Conflict", req, null, null)).when(inventoryClient).reserve(any());
        when(persistenceService.transition(eq(orderId), eq(OrderStatus.CANCELLED), eq("Insufficient stock"), eq("OrderCancelled"))).thenReturn(cancelled);

        OrderResponse response = sagaService.placeOrder(userId, "idem-oos", new CreateOrderRequest(1L, 500, "SUCCESS"));

        assertEquals(OrderStatus.CANCELLED, response.status());
        verifyNoInteractions(paymentClient);
    }
}
