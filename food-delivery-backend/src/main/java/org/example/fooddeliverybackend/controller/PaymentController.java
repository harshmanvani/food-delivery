package org.example.fooddeliverybackend.controller;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.PayOrderRequest;
import org.example.fooddeliverybackend.dto.PayOrderResponse;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.example.fooddeliverybackend.service.PaymentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/customers/{customerId}/orders/{orderId}/pay")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping
    public ResponseEntity<PayOrderResponse> payOrder(
            @PathVariable Long customerId,
            @PathVariable Long orderId,
            @RequestBody PayOrderRequest request
    ) {
        PayOrderResponse response = paymentService.payOrder(customerId, orderId, request);
        HttpStatus status = response.getPaymentStatus() == PaymentStatus.FAILED
                ? HttpStatus.PAYMENT_REQUIRED
                : HttpStatus.OK;
        return ResponseEntity.status(status).body(response);
    }
}
