package com.commerce.notification;

import com.commerce.notification.messaging.CommerceEventConsumer;
import com.commerce.notification.repository.NotificationLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CommerceEventConsumerTest {

    @Mock
    private NotificationLogRepository repository;

    private CommerceEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new CommerceEventConsumer(repository, new ObjectMapper());
    }

    @Test
    void duplicateEventIsIgnoredIdempotently() throws Exception {
        when(repository.existsByEventId("evt-123")).thenReturn(true);
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                "order-events", 0, 1L, "order-1", "{\"eventId\":\"evt-123\",\"status\":\"CONFIRMED\"}"
        );

        consumer.onEvent(record);

        verify(repository, never()).save(any());
    }

    @Test
    void newEventIsSaved() throws Exception {
        when(repository.existsByEventId("evt-456")).thenReturn(false);
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                "order-events", 0, 2L, "order-2", "{\"eventId\":\"evt-456\",\"status\":\"CONFIRMED\"}"
        );

        consumer.onEvent(record);

        verify(repository).save(any());
    }
}
