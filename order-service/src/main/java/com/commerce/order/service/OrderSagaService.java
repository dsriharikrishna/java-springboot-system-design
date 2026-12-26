package com.commerce.order.service;

import com.commerce.order.client.InventoryClient;
import com.commerce.order.client.PaymentClient;
import com.commerce.order.client.ProductClient;
import com.commerce.order.domain.OrderEntity;
import com.commerce.order.domain.OrderStatus;
import com.commerce.order.dto.CreateOrderRequest;
import com.commerce.order.dto.OrderResponse;
import com.commerce.order.dto.SalesStatsResponse;
import com.commerce.order.repository.OrderRepository;
import feign.FeignException;
import feign.RetryableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class OrderSagaService {

    private static final Logger log = LoggerFactory.getLogger(OrderSagaService.class);

    private final OrderRepository orderRepository;
    private final OrderPersistenceService persistenceService;
    private final ProductClient productClient;
    private final InventoryClient inventoryClient;
    private final PaymentClient paymentClient;

    public OrderSagaService(
            OrderRepository orderRepository,
            OrderPersistenceService persistenceService,
            ProductClient productClient,
            InventoryClient inventoryClient,
            PaymentClient paymentClient) {
        this.orderRepository = orderRepository;
        this.persistenceService = persistenceService;
        this.productClient = productClient;
        this.inventoryClient = inventoryClient;
        this.paymentClient = paymentClient;
    }

    /**
     * Orchestrates the Order Saga without holding a DB transaction open across remote calls.
     */
    public OrderResponse placeOrder(UUID userId, String idempotencyKey, CreateOrderRequest request) {
        Optional<OrderEntity> existing = orderRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }

        ProductClient.ProductDto product = productClient.getProduct(request.productId());
        OrderEntity order = persistenceService.createOrder(
                userId, product.id(), request.quantity(), product.priceInr(), idempotencyKey
        );

        try {
            inventoryClient.reserve(new InventoryClient.ReserveRequest(
                    order.getId(), order.getProductId(), order.getQuantity()
            ));
            order = persistenceService.transition(order.getId(), OrderStatus.STOCK_RESERVED, null, null);
        } catch (FeignException ex) {
            String reason = ex.status() == 409 ? "Insufficient stock" : "Inventory service unavailable";
            order = persistenceService.transition(order.getId(), OrderStatus.CANCELLED, reason, "OrderCancelled");
            return toResponse(order);
        }

        order = persistenceService.transition(order.getId(), OrderStatus.PAYMENT_PENDING, null, null);

        try {
            PaymentClient.PaymentDto payment = paymentClient.processPayment(
                    new PaymentClient.ProcessPaymentRequest(
                            order.getId(),
                            order.getTotalAmountInr(),
                            "pay-" + order.getId(),
                            request.paymentSimulationMode()
                    )
            );

            if ("SUCCEEDED".equalsIgnoreCase(payment.status())) {
                inventoryClient.confirm(new InventoryClient.OrderActionRequest(order.getId()));
                order = persistenceService.transition(order.getId(), OrderStatus.CONFIRMED, null, "OrderConfirmed");
            } else {
                compensateInventory(order.getId());
                order = persistenceService.transition(
                        order.getId(), OrderStatus.CANCELLED,
                        payment.failureReason() != null ? payment.failureReason() : "Payment failed",
                        "OrderCancelled"
                );
            }
        } catch (RetryableException timeoutEx) {
            log.warn("Payment timeout for order {}, marking PAYMENT_UNKNOWN", order.getId());
            order = persistenceService.transition(
                    order.getId(), OrderStatus.PAYMENT_UNKNOWN,
                    "Payment gateway timeout; pending reconciliation",
                    "OrderPaymentUnknown"
            );
        } catch (FeignException ex) {
            compensateInventory(order.getId());
            order = persistenceService.transition(
                    order.getId(), OrderStatus.CANCELLED, "Payment service error", "OrderCancelled"
            );
        }

        return toResponse(order);
    }

    private void compensateInventory(UUID orderId) {
        try {
            inventoryClient.release(new InventoryClient.OrderActionRequest(orderId));
        } catch (Exception ex) {
            log.error("Failed to release inventory for order {}; TTL expiry will recover", orderId, ex);
        }
    }

    public List<OrderResponse> getOrdersForUser(UUID userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(this::toResponse).toList();
    }

    public OrderResponse getOrder(UUID orderId, UUID requesterId, String role) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!"ADMIN".equalsIgnoreCase(role) && !order.getUserId().equals(requesterId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to view this order");
        }
        return toResponse(order);
    }

    public List<OrderResponse> getAllOrders() {
        return orderRepository.findAll().stream().map(this::toResponse).toList();
    }

    public SalesStatsResponse getSalesStats() {
        List<OrderEntity> all = orderRepository.findAll();
        long confirmed = all.stream().filter(o -> o.getStatus() == OrderStatus.CONFIRMED).count();
        long cancelled = all.stream().filter(o -> o.getStatus() == OrderStatus.CANCELLED).count();
        BigDecimal revenue = all.stream()
                .filter(o -> o.getStatus() == OrderStatus.CONFIRMED)
                .map(OrderEntity::getTotalAmountInr)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new SalesStatsResponse(all.size(), confirmed, cancelled, revenue);
    }

    private OrderResponse toResponse(OrderEntity o) {
        return new OrderResponse(
                o.getId(), o.getUserId(), o.getProductId(), o.getQuantity(),
                o.getUnitPriceInr(), o.getTotalAmountInr(), o.getStatus(), o.getFailureReason(), o.getCreatedAt()
        );
    }
}
