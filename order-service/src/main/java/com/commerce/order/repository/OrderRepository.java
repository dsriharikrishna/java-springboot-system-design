package com.commerce.order.repository;

import com.commerce.order.domain.OrderEntity;
import com.commerce.order.domain.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<OrderEntity, UUID> {
    Optional<OrderEntity> findByIdempotencyKey(String idempotencyKey);
    List<OrderEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
    long countByStatus(OrderStatus status);
}
