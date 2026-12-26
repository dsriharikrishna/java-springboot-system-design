package com.commerce.product.controller;

import com.commerce.product.dto.ProductResponse;
import com.commerce.product.dto.UpdatePriceRequest;
import com.commerce.product.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping({"/api/v1/products/{id}", "/internal/products/{id}"})
    public ProductResponse getProduct(@PathVariable Long id) {
        return productService.getProduct(id);
    }

    @PatchMapping("/api/v1/products/{id}/price")
    public ProductResponse updatePrice(
            @PathVariable Long id,
            @Valid @RequestBody UpdatePriceRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-User-Id", defaultValue = "admin") String userId) {
        if (!"ADMIN".equalsIgnoreCase(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN role required");
        }
        return productService.updatePrice(id, request.priceInr(), userId);
    }
}
