package com.commerce.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.math.BigDecimal;
import java.util.UUID;

@FeignClient(name = "payment-service", url = "${services.payment.url}")
public interface PaymentClient {

    @PostMapping("/internal/payments")
    PaymentDto processPayment(@RequestBody ProcessPaymentRequest request);

    record ProcessPaymentRequest(UUID orderId, BigDecimal amountInr, String idempotencyKey, String simulationMode) {}
    record PaymentDto(UUID paymentId, UUID orderId, BigDecimal amountInr, String status, String failureReason) {}
}
