package com.commerce.inventory;

import com.commerce.inventory.domain.InventoryEntity;
import com.commerce.inventory.domain.StockReservationEntity;
import com.commerce.inventory.dto.InventoryResponse;
import com.commerce.inventory.dto.ReserveStockRequest;
import com.commerce.inventory.exception.InsufficientStockException;
import com.commerce.inventory.repository.InventoryRepository;
import com.commerce.inventory.repository.StockReservationRepository;
import com.commerce.inventory.service.InventoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private InventoryRepository inventoryRepository;
    @Mock
    private StockReservationRepository reservationRepository;

    private InventoryService inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(inventoryRepository, reservationRepository, 300);
    }

    @Test
    void reserveLastItemPreventsOverselling() {
        InventoryEntity inv = new InventoryEntity(1L, 1, 0);
        when(reservationRepository.findByOrderId(any())).thenReturn(Optional.empty());
        when(inventoryRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(inv));
        when(inventoryRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(reservationRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        InventoryResponse first = inventoryService.reserve(new ReserveStockRequest(UUID.randomUUID(), 1L, 1));
        assertEquals(0, first.availableQty());
        assertEquals(1, first.reservedQty());

        assertThrows(InsufficientStockException.class, () ->
                inventoryService.reserve(new ReserveStockRequest(UUID.randomUUID(), 1L, 1)));
    }

    @Test
    void duplicateReserveForSameOrderIsIdempotent() {
        UUID orderId = UUID.randomUUID();
        InventoryEntity inv = new InventoryEntity(1L, 98, 2);
        when(reservationRepository.findByOrderId(orderId))
                .thenReturn(Optional.of(new StockReservationEntity(UUID.randomUUID(), orderId, 1L, 2, Instant.now().plusSeconds(60))));
        when(inventoryRepository.findById(1L)).thenReturn(Optional.of(inv));

        InventoryResponse response = inventoryService.reserve(new ReserveStockRequest(orderId, 1L, 2));

        assertEquals(98, response.availableQty());
        verify(inventoryRepository, never()).findByIdForUpdate(any());
    }
}
