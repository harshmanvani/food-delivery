package org.example.fooddeliverybackend.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistanceCalculatorTest {

    private final DistanceCalculator calculator = new DistanceCalculator();

    @Test
    void samePointHasZeroDistance() {
        double distance = calculator.distanceKm(
                new BigDecimal("12.9715987"),
                new BigDecimal("77.5945627"),
                new BigDecimal("12.9715987"),
                new BigDecimal("77.5945627")
        );

        assertEquals(0.0, distance, 1e-6);
    }

    @Test
    void closerPointHasSmallerDistance() {
        BigDecimal restaurantLat = new BigDecimal("12.9715987");
        BigDecimal restaurantLng = new BigDecimal("77.5945627");

        double nearDistance = calculator.distanceKm(
                restaurantLat, restaurantLng,
                new BigDecimal("12.9730000"), new BigDecimal("77.5960000")
        );
        double farDistance = calculator.distanceKm(
                restaurantLat, restaurantLng,
                new BigDecimal("12.9698196"), new BigDecimal("77.7499721")
        );

        assertTrue(nearDistance < farDistance);
        assertTrue(nearDistance > 0.1 && nearDistance < 0.5);
        assertTrue(farDistance > 15.0 && farDistance < 18.0);
    }
}
