package com.commerce.order.service;

import com.commerce.order.domain.OrderEntity;
import com.commerce.order.domain.OrderStatus;
import com.commerce.order.domain.OutboxEventEntity;
import com.commerce.order.repository.OrderRepository;
import com.commerce.order.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class OrderPersistenceService {

    private final OrderRepository orderRepository;
    private final OutboxEventRepository outboxEventRepository;

    public OrderPersistenceService(OrderRepository orderRepository, OutboxEventRepository outboxEventRepository) {
        this.orderRepository = orderRepository;
        this.outboxEventRepository = outboxEventRepository;
    }

    @Transactional
    public OrderEntity createOrder(UUID userId, Long productId, int quantity, BigDecimal unitPrice, String idempotencyKey) {
        OrderEntity order = new OrderEntity(
                UUID.randomUUID(), userId, productId, quantity, unitPrice, idempotencyKey
        );
        return orderRepository.save(order);
    }

    @Transactional
    public OrderEntity transition(UUID orderId, OrderStatus status, String reason, String outboxEventType) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));
        order.transitionTo(status, reason);
        orderRepository.save(order);

        if (outboxEventType != null) {
            String payload = String.format(
                    "{\"eventId\":\"%s\",\"orderId\":\"%s\",\"userId\":\"%s\",\"status\":\"%s\",\"totalAmountInr\":%s,\"reason\":\"%s\"}",
                    UUID.randomUUID(), order.getId(), order.getUserId(), status.name(),
                    order.getTotalAmountInr(), reason == null ? "" : reason
            );
            outboxEventRepository.save(new OutboxEventEntity(
                    UUID.randomUUID(), "ORDER", order.getId(), outboxEventType, payload
            ));
        }
        return order;
    }
}
