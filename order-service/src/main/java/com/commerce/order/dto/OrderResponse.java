package com.commerce.order.dto;

import com.commerce.order.domain.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderResponse(
        UUID orderId,
        UUID userId,
        Long productId,
        int quantity,
        BigDecimal unitPriceInr,
        BigDecimal totalAmountInr,
        OrderStatus status,
        String failureReason,
        Instant createdAt
) {}
