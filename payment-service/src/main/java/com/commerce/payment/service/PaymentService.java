package com.commerce.payment.service;

import com.commerce.payment.domain.PaymentEntity;
import com.commerce.payment.domain.PaymentStatus;
import com.commerce.payment.dto.PaymentResponse;
import com.commerce.payment.dto.ProcessPaymentRequest;
import com.commerce.payment.repository.PaymentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public PaymentService(PaymentRepository paymentRepository, KafkaTemplate<String, String> kafkaTemplate) {
        this.paymentRepository = paymentRepository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Transactional
    public PaymentResponse processPayment(ProcessPaymentRequest request) {
        Optional<PaymentEntity> existingByKey = paymentRepository.findByIdempotencyKey(request.idempotencyKey());
        if (existingByKey.isPresent()) {
            return toResponse(existingByKey.get());
        }
        Optional<PaymentEntity> existingByOrder = paymentRepository.findByOrderId(request.orderId());
        if (existingByOrder.isPresent()) {
            return toResponse(existingByOrder.get());
        }

        if ("TIMEOUT".equalsIgnoreCase(request.simulationMode())) {
            try {
                Thread.sleep(6000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        boolean failed = "FAIL".equalsIgnoreCase(request.simulationMode());
        PaymentStatus status = failed ? PaymentStatus.FAILED : PaymentStatus.SUCCEEDED;
        String reason = failed ? "Simulated card declined" : null;

        PaymentEntity saved = paymentRepository.save(new PaymentEntity(
                UUID.randomUUID(),
                request.orderId(),
                request.amountInr(),
                status,
                request.idempotencyKey(),
                reason
        ));

        String eventPayload = String.format(
                "{\"eventId\":\"%s\",\"orderId\":\"%s\",\"paymentId\":\"%s\",\"status\":\"%s\",\"amountInr\":%s}",
                UUID.randomUUID(), saved.getOrderId(), saved.getId(), saved.getStatus(), saved.getAmountInr()
        );
        kafkaTemplate.send("payment-events", saved.getOrderId().toString(), eventPayload);

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getByOrderId(UUID orderId) {
        PaymentEntity entity = paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found for order: " + orderId));
        return toResponse(entity);
    }

    private PaymentResponse toResponse(PaymentEntity e) {
        return new PaymentResponse(
                e.getId(), e.getOrderId(), e.getAmountInr(), e.getStatus(), e.getFailureReason(), e.getCreatedAt()
        );
    }
}
