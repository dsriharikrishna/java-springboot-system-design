package com.commerce.payment.dto;

import com.commerce.payment.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID paymentId,
        UUID orderId,
        BigDecimal amountInr,
        PaymentStatus status,
        String failureReason,
        Instant createdAt
) {}
