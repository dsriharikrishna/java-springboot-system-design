package com.commerce.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record UpdatePriceRequest(
        @NotNull @DecimalMin(value = "1.00") BigDecimal priceInr
) {}
