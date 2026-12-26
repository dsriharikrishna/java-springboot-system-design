package com.commerce.inventory.controller;

import com.commerce.inventory.dto.AdjustStockRequest;
import com.commerce.inventory.dto.InventoryResponse;
import com.commerce.inventory.dto.OrderActionRequest;
import com.commerce.inventory.dto.ReserveStockRequest;
import com.commerce.inventory.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping("/api/v1/inventory/{productId}")
    public InventoryResponse getInventory(@PathVariable Long productId) {
        return inventoryService.getInventory(productId);
    }

    @PostMapping("/api/v1/inventory/{productId}/adjust")
    public InventoryResponse adjustStock(
            @PathVariable Long productId,
            @RequestBody AdjustStockRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        if (!"ADMIN".equalsIgnoreCase(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN role required");
        }
        return inventoryService.adjustStock(productId, request.delta());
    }

    @PostMapping("/internal/inventory/reserve")
    public InventoryResponse reserve(@Valid @RequestBody ReserveStockRequest request) {
        return inventoryService.reserve(request);
    }

    @PostMapping("/internal/inventory/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(@Valid @RequestBody OrderActionRequest request) {
        inventoryService.confirm(request.orderId());
    }

    @PostMapping("/internal/inventory/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@Valid @RequestBody OrderActionRequest request) {
        inventoryService.release(request.orderId());
    }
}
