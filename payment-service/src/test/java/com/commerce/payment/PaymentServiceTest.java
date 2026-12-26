package com.commerce.payment;

import com.commerce.payment.domain.PaymentEntity;
import com.commerce.payment.domain.PaymentStatus;
import com.commerce.payment.dto.PaymentResponse;
import com.commerce.payment.dto.ProcessPaymentRequest;
import com.commerce.payment.repository.PaymentRepository;
import com.commerce.payment.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(paymentRepository, kafkaTemplate);
    }

    @Test
    void duplicatePaymentRequestReturnsExistingWithoutDoubleCharge() {
        UUID orderId = UUID.randomUUID();
        PaymentEntity existing = new PaymentEntity(
                UUID.randomUUID(), orderId, new BigDecimal("1999.00"),
                PaymentStatus.SUCCEEDED, "key-1", null
        );
        when(paymentRepository.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existing));

        PaymentResponse response = paymentService.processPayment(
                new ProcessPaymentRequest(orderId, new BigDecimal("1999.00"), "key-1", "SUCCESS")
        );

        assertEquals(existing.getId(), response.paymentId());
        verify(paymentRepository, never()).save(any());
        verify(kafkaTemplate, never()).send(any(), any(), any());
    }

    @Test
    void simulatedFailRecordsFailedPayment() {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.findByIdempotencyKey("key-2")).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(paymentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.processPayment(
                new ProcessPaymentRequest(orderId, new BigDecimal("1999.00"), "key-2", "FAIL")
        );

        assertEquals(PaymentStatus.FAILED, response.status());
        assertNotNull(response.failureReason());
    }
}
