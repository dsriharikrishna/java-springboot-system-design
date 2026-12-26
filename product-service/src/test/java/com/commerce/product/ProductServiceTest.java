package com.commerce.product;

import com.commerce.product.domain.ProductEntity;
import com.commerce.product.dto.ProductResponse;
import com.commerce.product.exception.ProductNotFoundException;
import com.commerce.product.repository.PriceHistoryRepository;
import com.commerce.product.repository.ProductRepository;
import com.commerce.product.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private PriceHistoryRepository priceHistoryRepository;

    private ProductService productService;

    @BeforeEach
    void setUp() {
        productService = new ProductService(productRepository, priceHistoryRepository);
    }

    @Test
    void getMissingProductThrowsNotFound() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ProductNotFoundException.class, () -> productService.getProduct(99L));
    }

    @Test
    void updatePricePersistsAuditHistory() throws Exception {
        ProductEntity entity = new ProductEntityMock(1L, "Wireless Headphones Pro", new BigDecimal("1999.00"));
        when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
        when(productRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse updated = productService.updatePrice(1L, new BigDecimal("2199.00"), "admin-1");

        assertEquals(new BigDecimal("2199.00"), updated.priceInr());
        verify(priceHistoryRepository).save(any());
    }

    static class ProductEntityMock extends ProductEntity {
        private final Long id;
        private final String name;
        private BigDecimal priceInr;

        ProductEntityMock(Long id, String name, BigDecimal priceInr) {
            this.id = id;
            this.name = name;
            this.priceInr = priceInr;
        }

        @Override public Long getId() { return id; }
        @Override public String getName() { return name; }
        @Override public String getDescription() { return "Desc"; }
        @Override public BigDecimal getPriceInr() { return priceInr; }
        @Override public void updatePrice(BigDecimal newPrice) { this.priceInr = newPrice; }
    }
}
