package com.commerce.product.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "price_history")
public class PriceHistoryEntity {

    @Id
    private UUID id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "old_price_inr", nullable = false, precision = 12, scale = 2)
    private BigDecimal oldPriceInr;

    @Column(name = "new_price_inr", nullable = false, precision = 12, scale = 2)
    private BigDecimal newPriceInr;

    @Column(name = "changed_by", nullable = false, length = 100)
    private String changedBy;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected PriceHistoryEntity() {}

    public PriceHistoryEntity(UUID id, Long productId, BigDecimal oldPriceInr, BigDecimal newPriceInr, String changedBy) {
        this.id = id;
        this.productId = productId;
        this.oldPriceInr = oldPriceInr;
        this.newPriceInr = newPriceInr;
        this.changedBy = changedBy;
        this.changedAt = Instant.now();
    }
}
