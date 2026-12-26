package com.commerce.payment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record ProcessPaymentRequest(
        @NotNull UUID orderId,
        @NotNull @DecimalMin("1.00") BigDecimal amountInr,
        @NotBlank String idempotencyKey,
        String simulationMode // SUCCESS (default), FAIL, TIMEOUT
) {}
