package com.commerce.inventory.repository;

import com.commerce.inventory.domain.ReservationStatus;
import com.commerce.inventory.domain.StockReservationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockReservationRepository extends JpaRepository<StockReservationEntity, UUID> {
    Optional<StockReservationEntity> findByOrderId(UUID orderId);
    List<StockReservationEntity> findByStatusAndExpiresAtBefore(ReservationStatus status, Instant cutoff);
}
