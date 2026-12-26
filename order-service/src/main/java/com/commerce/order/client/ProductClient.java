package com.commerce.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.math.BigDecimal;

@FeignClient(name = "product-service", url = "${services.product.url}")
public interface ProductClient {

    @GetMapping("/internal/products/{id}")
    ProductDto getProduct(@PathVariable("id") Long id);

    record ProductDto(Long id, String name, BigDecimal priceInr) {}
}
