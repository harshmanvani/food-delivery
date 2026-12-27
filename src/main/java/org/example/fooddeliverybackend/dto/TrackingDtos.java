package org.example.fooddeliverybackend.dto;

import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class TrackingDtos {

    private TrackingDtos() {
    }

    public record RestaurantInfo(
            Long id,
            String name,
            BigDecimal latitude,
            BigDecimal longitude
    ) {}

    public record DeliveryInfo(
            String address,
            BigDecimal latitude,
            BigDecimal longitude
    ) {}

    public record RiderInfo(
            Long riderId,
            String name,
            BigDecimal latitude,
            BigDecimal longitude,
            LocalDateTime locationUpdatedAt
    ) {}

    public record TrackingSnapshotResponse(
            Long orderId,
            OrderStatus status,
            PaymentStatus paymentStatus,
            boolean terminal,
            RestaurantInfo restaurant,
            DeliveryInfo delivery,
            RiderInfo rider,
            Integer etaMinutes,
            LocalDateTime updatedAt
    ) {}

    public record LocationUpdateEvent(
            Long orderId,
            Long riderId,
            BigDecimal latitude,
            BigDecimal longitude,
            LocalDateTime updatedAt,
            Integer etaMinutes
    ) {}

    public record StatusUpdateEvent(
            Long orderId,
            OrderStatus status,
            PaymentStatus paymentStatus,
            Long riderId,
            Integer etaMinutes,
            LocalDateTime updatedAt
    ) {}

    public record TrackingEndedEvent(
            Long orderId,
            OrderStatus status,
            Integer etaMinutes,
            String message
    ) {}

    // Internal domain events published inside DB transactions and handled AFTER_COMMIT.
    public record OrderStatusChangedEvent(Long orderId) {}

    public record RiderLocationChangedEvent(
            Long riderId,
            BigDecimal latitude,
            BigDecimal longitude,
            LocalDateTime updatedAt
    ) {}
}
