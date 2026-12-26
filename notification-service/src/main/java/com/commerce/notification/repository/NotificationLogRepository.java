package com.commerce.notification.repository;

import com.commerce.notification.domain.NotificationLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface NotificationLogRepository extends JpaRepository<NotificationLogEntity, UUID> {
    boolean existsByEventId(String eventId);
}
