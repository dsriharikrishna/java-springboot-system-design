package com.commerce.product.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse(
        Long id,
        String name,
        String description,
        BigDecimal priceInr,
        Instant updatedAt
) implements Serializable {}
