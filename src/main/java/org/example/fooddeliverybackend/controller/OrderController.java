package org.example.fooddeliverybackend.controller;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.PlaceOrderRequest;
import org.example.fooddeliverybackend.dto.PlaceOrderResponse;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingSnapshotResponse;
import org.example.fooddeliverybackend.service.OrderService;
import org.example.fooddeliverybackend.service.OrderService.CustomerOrderResponse;
import org.example.fooddeliverybackend.service.OrderTrackingHub;
import org.example.fooddeliverybackend.service.OrderTrackingService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/customers/{customerId}/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderTrackingService orderTrackingService;
    private final OrderTrackingHub orderTrackingHub;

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

    @GetMapping("/{orderId}/tracking")
    public TrackingSnapshotResponse getOrderTracking(
            @PathVariable Long customerId,
            @PathVariable Long orderId
    ) {
        return orderTrackingService.getTrackingSnapshot(customerId, orderId);
    }

    @GetMapping(value = "/{orderId}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter trackOrder(
            @PathVariable Long customerId,
            @PathVariable Long orderId
    ) {
        // Call getTrackingSnapshot through Spring's proxy so the read-only DB transaction
        // finishes and releases its connection before opening the long-lived SSE stream.
        TrackingSnapshotResponse snapshot = orderTrackingService.getTrackingSnapshot(customerId, orderId);
        return orderTrackingHub.subscribe(orderId, snapshot);
    }
}
