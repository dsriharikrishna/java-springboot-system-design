package com.commerce.product.service;

import com.commerce.product.domain.PriceHistoryEntity;
import com.commerce.product.domain.ProductEntity;
import com.commerce.product.dto.ProductResponse;
import com.commerce.product.exception.ProductNotFoundException;
import com.commerce.product.repository.PriceHistoryRepository;
import com.commerce.product.repository.ProductRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final PriceHistoryRepository priceHistoryRepository;

    public ProductService(ProductRepository productRepository, PriceHistoryRepository priceHistoryRepository) {
        this.productRepository = productRepository;
        this.priceHistoryRepository = priceHistoryRepository;
    }

    @Cacheable(value = "products", key = "#id")
    @Transactional(readOnly = true)
    public ProductResponse getProduct(Long id) {
        ProductEntity product = productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        return toResponse(product);
    }

    @CacheEvict(value = "products", key = "#id")
    @Transactional
    public ProductResponse updatePrice(Long id, BigDecimal newPrice, String adminUser) {
        ProductEntity product = productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));

        BigDecimal oldPrice = product.getPriceInr();
        product.updatePrice(newPrice);
        productRepository.save(product);

        priceHistoryRepository.save(new PriceHistoryEntity(
                UUID.randomUUID(), id, oldPrice, newPrice, adminUser
        ));
        return toResponse(product);
    }

    private ProductResponse toResponse(ProductEntity p) {
        return new ProductResponse(p.getId(), p.getName(), p.getDescription(), p.getPriceInr(), p.getUpdatedAt());
    }
}
