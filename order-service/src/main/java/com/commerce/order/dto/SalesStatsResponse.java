package com.commerce.order.dto;

import java.math.BigDecimal;

public record SalesStatsResponse(
        long totalOrders,
        long confirmedOrders,
        long cancelledOrders,
        BigDecimal totalConfirmedRevenueInr
) {}
