package com.commerce.notification.messaging;

import com.commerce.notification.domain.NotificationLogEntity;
import com.commerce.notification.repository.NotificationLogRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
public class CommerceEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(CommerceEventConsumer.class);

    private final NotificationLogRepository repository;
    private final ObjectMapper objectMapper;

    public CommerceEventConsumer(NotificationLogRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = {"order-events", "payment-events"}, groupId = "notification-service")
    @Transactional
    public void onEvent(ConsumerRecord<String, String> record) throws Exception {
        JsonNode node = objectMapper.readTree(record.value());
        String eventId = node.hasNonNull("eventId")
                ? node.get("eventId").asText()
                : record.topic() + "-" + record.partition() + "-" + record.offset();

        if (repository.existsByEventId(eventId)) {
            log.info("Duplicate event {} ignored (idempotent consumer)", eventId);
            return;
        }

        repository.save(new NotificationLogEntity(
                UUID.randomUUID(), eventId, record.topic(), record.key(), record.value()
        ));
        log.info("Simulated notification dispatched for topic={} key={} eventId={}",
                record.topic(), record.key(), eventId);
    }
}
