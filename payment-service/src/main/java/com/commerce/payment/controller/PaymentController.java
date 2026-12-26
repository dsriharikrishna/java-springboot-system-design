package com.commerce.payment.controller;

import com.commerce.payment.dto.PaymentResponse;
import com.commerce.payment.dto.ProcessPaymentRequest;
import com.commerce.payment.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/internal/payments")
    public PaymentResponse process(@Valid @RequestBody ProcessPaymentRequest request) {
        return paymentService.processPayment(request);
    }

    @GetMapping("/api/v1/payments/order/{orderId}")
    public PaymentResponse getByOrder(@PathVariable UUID orderId) {
        return paymentService.getByOrderId(orderId);
    }
}
