package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.entity.OrderStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Estimates delivery arrival time (in minutes) from straight-line Haversine distance.
 *
 * Formula:
 *
 *   roadDistanceKm = straightLineKm * roadFactor   (default: 1.3)
 *   etaMinutes= ceil((roadDistanceKm / avgSpeedKmh) * 60)  (default speed: 25 km/h)
 *
 *
 *
 *   {@code PICKED_UP}: distance from rider to customer.</li>
 *   {@code ACCEPTED} / {@code READY_FOR_PICKUP}: (rider to restaurant) + (restaurant to customer).</li>
 *   {@code DELIVERED}: returns {@code 0}.</li>
 *   Other statuses or missing coordinates: returns {@code null}.</li>
 *
 */
@Component
public class EtaCalculator {

    private final DistanceCalculator distanceCalculator;
    private final double roadFactor;
    private final double avgSpeedKmh;

    public EtaCalculator(
            DistanceCalculator distanceCalculator,
            @Value("${app.eta.road-factor:1.3}") double roadFactor,
            @Value("${app.eta.avg-speed-kmh:25.0}") double avgSpeedKmh
    ) {
        if (roadFactor <= 0) {
            throw new IllegalArgumentException("app.eta.road-factor must be positive");
        }
        if (avgSpeedKmh <= 0) {
            throw new IllegalArgumentException("app.eta.avg-speed-kmh must be positive");
        }
        this.distanceCalculator = distanceCalculator;
        this.roadFactor = roadFactor;
        this.avgSpeedKmh = avgSpeedKmh;
    }

    public Integer calculateEtaMinutes(
            OrderStatus status,
            BigDecimal riderLat,
            BigDecimal riderLng,
            BigDecimal restaurantLat,
            BigDecimal restaurantLng,
            BigDecimal deliveryLat,
            BigDecimal deliveryLng
    ) {
        if (status == null) {
            return null;
        }
        if (status == OrderStatus.DELIVERED) {
            return 0;
        }
        if (riderLat == null || riderLng == null || deliveryLat == null || deliveryLng == null) {
            return null;
        }

        double straightLineKm;
        switch (status) {
            case PICKED_UP -> straightLineKm = distanceCalculator.distanceKm(
                    riderLat, riderLng, deliveryLat, deliveryLng
            );
            case ACCEPTED, READY_FOR_PICKUP -> {
                if (restaurantLat == null || restaurantLng == null) {
                    return null;
                }
                double toRestaurant = distanceCalculator.distanceKm(
                        riderLat, riderLng, restaurantLat, restaurantLng
                );
                double toCustomer = distanceCalculator.distanceKm(
                        restaurantLat, restaurantLng, deliveryLat, deliveryLng
                );
                straightLineKm = toRestaurant + toCustomer;
            }
            default -> {
                return null;
            }
        }

        double roadDistanceKm = straightLineKm * roadFactor;
        double minutes = (roadDistanceKm / avgSpeedKmh) * 60.0;
        return Math.max(1, (int) Math.ceil(minutes));
    }
}
