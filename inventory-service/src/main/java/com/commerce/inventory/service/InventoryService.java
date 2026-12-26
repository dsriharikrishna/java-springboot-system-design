package com.commerce.inventory.service;

import com.commerce.inventory.domain.InventoryEntity;
import com.commerce.inventory.domain.ReservationStatus;
import com.commerce.inventory.domain.StockReservationEntity;
import com.commerce.inventory.dto.InventoryResponse;
import com.commerce.inventory.dto.ReserveStockRequest;
import com.commerce.inventory.repository.InventoryRepository;
import com.commerce.inventory.repository.StockReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final InventoryRepository inventoryRepository;
    private final StockReservationRepository reservationRepository;
    private final long reservationTtlSeconds;

    public InventoryService(
            InventoryRepository inventoryRepository,
            StockReservationRepository reservationRepository,
            @Value("${app.inventory.reservation-ttl-seconds:300}") long reservationTtlSeconds) {
        this.inventoryRepository = inventoryRepository;
        this.reservationRepository = reservationRepository;
        this.reservationTtlSeconds = reservationTtlSeconds;
    }

    @Transactional(readOnly = true)
    public InventoryResponse getInventory(Long productId) {
        InventoryEntity inv = inventoryRepository.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory not found for product: " + productId));
        return toResponse(inv);
    }

    @Transactional
    public InventoryResponse adjustStock(Long productId, int delta) {
        InventoryEntity inv = inventoryRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory not found for product: " + productId));
        inv.adjustAvailable(delta);
        return toResponse(inventoryRepository.save(inv));
    }

    @Transactional
    public InventoryResponse reserve(ReserveStockRequest request) {
        Optional<StockReservationEntity> existing = reservationRepository.findByOrderId(request.orderId());
        if (existing.isPresent()) {
            return getInventory(request.productId());
        }

        InventoryEntity inv = inventoryRepository.findByIdForUpdate(request.productId())
                .orElseThrow(() -> new IllegalArgumentException("Inventory not found for product: " + request.productId()));

        inv.reserve(request.quantity());
        inventoryRepository.save(inv);

        reservationRepository.save(new StockReservationEntity(
                UUID.randomUUID(),
                request.orderId(),
                request.productId(),
                request.quantity(),
                Instant.now().plusSeconds(reservationTtlSeconds)
        ));
        return toResponse(inv);
    }

    @Transactional
    public void confirm(UUID orderId) {
        StockReservationEntity res = reservationRepository.findByOrderId(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Reservation not found for order: " + orderId));
        if (res.getStatus() == ReservationStatus.CONFIRMED) {
            return;
        }
        if (res.getStatus() != ReservationStatus.RESERVED) {
            throw new IllegalStateException("Cannot confirm reservation in state: " + res.getStatus());
        }

        InventoryEntity inv = inventoryRepository.findByIdForUpdate(res.getProductId())
                .orElseThrow();
        inv.confirm(res.getQuantity());
        res.setStatus(ReservationStatus.CONFIRMED);
        inventoryRepository.save(inv);
        reservationRepository.save(res);
    }

    @Transactional
    public void release(UUID orderId) {
        Optional<StockReservationEntity> maybeRes = reservationRepository.findByOrderId(orderId);
        if (maybeRes.isEmpty()) {
            return;
        }
        StockReservationEntity res = maybeRes.get();
        if (res.getStatus() != ReservationStatus.RESERVED) {
            return;
        }
        InventoryEntity inv = inventoryRepository.findByIdForUpdate(res.getProductId())
                .orElseThrow();
        inv.release(res.getQuantity());
        res.setStatus(ReservationStatus.RELEASED);
        inventoryRepository.save(inv);
        reservationRepository.save(res);
    }

    @Scheduled(fixedDelay = 30000)
    @Transactional
    public void expireStaleReservations() {
        List<StockReservationEntity> expired = reservationRepository
                .findByStatusAndExpiresAtBefore(ReservationStatus.RESERVED, Instant.now());
        for (StockReservationEntity res : expired) {
            InventoryEntity inv = inventoryRepository.findByIdForUpdate(res.getProductId())
                    .orElseThrow();
            inv.release(res.getQuantity());
            res.setStatus(ReservationStatus.EXPIRED);
            inventoryRepository.save(inv);
            reservationRepository.save(res);
            log.info("Expired stale reservation {} for order {}", res.getId(), res.getOrderId());
        }
    }

    private InventoryResponse toResponse(InventoryEntity inv) {
        return new InventoryResponse(inv.getProductId(), inv.getAvailableQty(), inv.getReservedQty(), inv.getUpdatedAt());
    }
}
