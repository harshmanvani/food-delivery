package org.example.fooddeliverybackend.controller;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.service.RiderService;
import org.example.fooddeliverybackend.service.RiderService.RiderActiveOrderResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderLocationResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderOrderResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderRequestActionResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderRequestResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderStatusResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/riders/{riderId}")
@RequiredArgsConstructor
public class RiderController {

    public record UpdateRiderStatusRequest(Boolean online) {}

    public record UpdateRiderLocationRequest(
            BigDecimal latitude,
            BigDecimal longitude,
            LocalDateTime recordedAt
    ) {}

    private final RiderService riderService;

    @PutMapping("/status")
    public RiderStatusResponse updateStatus(
            @PathVariable Long riderId,
            @RequestBody UpdateRiderStatusRequest request
    ) {
        return riderService.updateStatus(riderId, request == null ? null : request.online());
    }

    @PutMapping("/location")
    public RiderLocationResponse updateLocation(
            @PathVariable Long riderId,
            @RequestBody UpdateRiderLocationRequest request
    ) {
        if (request == null) {
            return riderService.updateLocation(riderId, null, null, null);
        }
        return riderService.updateLocation(
                riderId,
                request.latitude(),
                request.longitude(),
                request.recordedAt()
        );
    }

    @GetMapping("/requests")
    public List<RiderRequestResponse> getPendingRequests(@PathVariable Long riderId) {
        return riderService.getPendingRequests(riderId);
    }

    @PutMapping("/requests/{requestId}/accept")
    public RiderRequestActionResponse acceptRequest(
            @PathVariable Long riderId,
            @PathVariable Long requestId
    ) {
        return riderService.acceptRequest(riderId, requestId);
    }

    @PutMapping("/requests/{requestId}/reject")
    public RiderRequestActionResponse rejectRequest(
            @PathVariable Long riderId,
            @PathVariable Long requestId
    ) {
        return riderService.rejectRequest(riderId, requestId);
    }

    @GetMapping("/orders/active")
    public ResponseEntity<RiderActiveOrderResponse> getActiveOrder(@PathVariable Long riderId) {
        return riderService.getActiveOrder(riderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/orders/{orderId}/pickup")
    public RiderOrderResponse pickupOrder(
            @PathVariable Long riderId,
            @PathVariable Long orderId
    ) {
        return riderService.pickupOrder(riderId, orderId);
    }

    @PutMapping("/orders/{orderId}/deliver")
    public RiderOrderResponse deliverOrder(
            @PathVariable Long riderId,
            @PathVariable Long orderId
    ) {
        return riderService.deliverOrder(riderId, orderId);
    }
}
