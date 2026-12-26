package com.commerce.inventory.dto;

import java.time.Instant;

public record InventoryResponse(
        Long productId,
        int availableQty,
        int reservedQty,
        Instant updatedAt
) {}
