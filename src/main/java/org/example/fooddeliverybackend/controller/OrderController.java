package org.example.fooddeliverybackend.controller;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.PlaceOrderRequest;
import org.example.fooddeliverybackend.dto.PlaceOrderResponse;
import org.example.fooddeliverybackend.service.OrderService;
import org.example.fooddeliverybackend.service.OrderService.CustomerOrderResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/customers/{customerId}/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    public ResponseEntity<PlaceOrderResponse> placeOrder(
            @PathVariable Long customerId,
            @RequestBody PlaceOrderRequest request
    ) {
        PlaceOrderResponse response = orderService.placeOrder(customerId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{orderId}")
    public CustomerOrderResponse getOrderStatus(
            @PathVariable Long customerId,
            @PathVariable Long orderId
    ) {
        return orderService.getOrderStatus(customerId, orderId);
    }
}
