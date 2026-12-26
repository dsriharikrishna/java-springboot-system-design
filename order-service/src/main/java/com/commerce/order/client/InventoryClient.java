package com.commerce.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.UUID;

@FeignClient(name = "inventory-service", url = "${services.inventory.url}")
public interface InventoryClient {

    @PostMapping("/internal/inventory/reserve")
    void reserve(@RequestBody ReserveRequest request);

    @PostMapping("/internal/inventory/confirm")
    void confirm(@RequestBody OrderActionRequest request);

    @PostMapping("/internal/inventory/release")
    void release(@RequestBody OrderActionRequest request);

    record ReserveRequest(UUID orderId, Long productId, int quantity) {}
    record OrderActionRequest(UUID orderId) {}
}
