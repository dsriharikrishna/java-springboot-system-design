package com.commerce.order.controller;

import com.commerce.order.dto.CreateOrderRequest;
import com.commerce.order.dto.OrderResponse;
import com.commerce.order.dto.SalesStatsResponse;
import com.commerce.order.service.OrderSagaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderSagaService orderSagaService;

    public OrderController(OrderSagaService orderSagaService) {
        this.orderSagaService = orderSagaService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse createOrder(
            @RequestHeader("X-User-Id") UUID userId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        return orderSagaService.placeOrder(userId, idempotencyKey, request);
    }

    @GetMapping
    public List<OrderResponse> myOrders(@RequestHeader("X-User-Id") UUID userId) {
        return orderSagaService.getOrdersForUser(userId);
    }

    @GetMapping("/{id}")
    public OrderResponse getOrder(
            @PathVariable UUID id,
            @RequestHeader("X-User-Id") UUID userId,
            @RequestHeader(value = "X-User-Role", defaultValue = "CUSTOMER") String role) {
        return orderSagaService.getOrder(id, userId, role);
    }

    @GetMapping("/admin/all")
    public List<OrderResponse> allOrders(@RequestHeader(value = "X-User-Role", required = false) String role) {
        requireAdmin(role);
        return orderSagaService.getAllOrders();
    }

    @GetMapping("/admin/stats")
    public SalesStatsResponse stats(@RequestHeader(value = "X-User-Role", required = false) String role) {
        requireAdmin(role);
        return orderSagaService.getSalesStats();
    }

    private void requireAdmin(String role) {
        if (!"ADMIN".equalsIgnoreCase(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN role required");
        }
    }
}
