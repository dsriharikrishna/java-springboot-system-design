package com.commerce.inventory.domain;

import com.commerce.inventory.exception.InsufficientStockException;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "inventory")
public class InventoryEntity {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Column(name = "available_qty", nullable = false)
    private int availableQty;

    @Column(name = "reserved_qty", nullable = false)
    private int reservedQty;

    @Version
    private Long version;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InventoryEntity() {}

    public InventoryEntity(Long productId, int availableQty, int reservedQty) {
        this.productId = productId;
        this.availableQty = availableQty;
        this.reservedQty = reservedQty;
        this.updatedAt = Instant.now();
    }

    public Long getProductId() { return productId; }
    public int getAvailableQty() { return availableQty; }
    public int getReservedQty() { return reservedQty; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void reserve(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        if (this.availableQty < quantity) {
            throw new InsufficientStockException(
                    "Insufficient stock for product " + productId + ": requested=" + quantity + ", available=" + availableQty);
        }
        this.availableQty -= quantity;
        this.reservedQty += quantity;
        this.updatedAt = Instant.now();
    }

    public void confirm(int quantity) {
        if (this.reservedQty < quantity) {
            throw new IllegalStateException("Reserved quantity underflow");
        }
        this.reservedQty -= quantity;
        this.updatedAt = Instant.now();
    }

    public void release(int quantity) {
        if (this.reservedQty < quantity) {
            throw new IllegalStateException("Reserved quantity underflow on release");
        }
        this.reservedQty -= quantity;
        this.availableQty += quantity;
        this.updatedAt = Instant.now();
    }

    public void adjustAvailable(int delta) {
        int next = this.availableQty + delta;
        if (next < 0) {
            throw new IllegalArgumentException("Adjusted available stock cannot be negative");
        }
        this.availableQty = next;
        this.updatedAt = Instant.now();
    }
}
