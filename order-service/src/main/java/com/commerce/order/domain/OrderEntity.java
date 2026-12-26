package com.commerce.order.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class OrderEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_price_inr", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPriceInr;

    @Column(name = "total_amount_inr", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmountInr;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private OrderStatus status;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OrderEntity() {}

    public OrderEntity(UUID id, UUID userId, Long productId, int quantity,
                       BigDecimal unitPriceInr, String idempotencyKey) {
        this.id = id;
        this.userId = userId;
        this.productId = productId;
        this.quantity = quantity;
        this.unitPriceInr = unitPriceInr;
        this.totalAmountInr = unitPriceInr.multiply(BigDecimal.valueOf(quantity));
        this.status = OrderStatus.CREATED;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public Long getProductId() { return productId; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitPriceInr() { return unitPriceInr; }
    public BigDecimal getTotalAmountInr() { return totalAmountInr; }
    public OrderStatus getStatus() { return status; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void transitionTo(OrderStatus next, String reason) {
        this.status = next;
        this.failureReason = reason;
        this.updatedAt = Instant.now();
    }
}
