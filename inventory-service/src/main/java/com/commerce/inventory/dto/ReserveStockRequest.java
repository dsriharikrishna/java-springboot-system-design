package com.commerce.inventory.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ReserveStockRequest(
        @NotNull UUID orderId,
        @NotNull Long productId,
        @Min(1) int quantity
) {}
