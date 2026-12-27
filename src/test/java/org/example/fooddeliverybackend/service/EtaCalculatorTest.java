package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.entity.OrderStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EtaCalculatorTest {

    private final DistanceCalculator distanceCalculator = new DistanceCalculator();
    private final EtaCalculator etaCalculator = new EtaCalculator(distanceCalculator, 1.3, 25.0);

    private static final BigDecimal REST_LAT = new BigDecimal("12.9715987");
    private static final BigDecimal REST_LNG = new BigDecimal("77.5945627");
    private static final BigDecimal CUST_LAT = new BigDecimal("12.9756000");
    private static final BigDecimal CUST_LNG = new BigDecimal("77.6066000");

    @Test
    void returnsZeroWhenDelivered() {
        Integer eta = etaCalculator.calculateEtaMinutes(
                OrderStatus.DELIVERED,
                CUST_LAT, CUST_LNG,
                REST_LAT, REST_LNG,
                CUST_LAT, CUST_LNG
        );
        assertEquals(0, eta);
    }

    @Test
    void returnsNullForNonTrackableStatuses() {
        assertNull(etaCalculator.calculateEtaMinutes(null, REST_LAT, REST_LNG, REST_LAT, REST_LNG, CUST_LAT, CUST_LNG));
        assertNull(etaCalculator.calculateEtaMinutes(OrderStatus.PAYMENT_PENDING, REST_LAT, REST_LNG, REST_LAT, REST_LNG, CUST_LAT, CUST_LNG));
        assertNull(etaCalculator.calculateEtaMinutes(OrderStatus.PLACED, REST_LAT, REST_LNG, REST_LAT, REST_LNG, CUST_LAT, CUST_LNG));
        assertNull(etaCalculator.calculateEtaMinutes(OrderStatus.CANCELLED, REST_LAT, REST_LNG, REST_LAT, REST_LNG, CUST_LAT, CUST_LNG));
        assertNull(etaCalculator.calculateEtaMinutes(OrderStatus.REJECTED, REST_LAT, REST_LNG, REST_LAT, REST_LNG, CUST_LAT, CUST_LNG));
        assertNull(etaCalculator.calculateEtaMinutes(OrderStatus.FAILED, REST_LAT, REST_LNG, REST_LAT, REST_LNG, CUST_LAT, CUST_LNG));
    }

    @Test
    void returnsNullWhenCoordinatesAreMissing() {
        assertNull(etaCalculator.calculateEtaMinutes(OrderStatus.PICKED_UP, null, REST_LNG, REST_LAT, REST_LNG, CUST_LAT, CUST_LNG));
        assertNull(etaCalculator.calculateEtaMinutes(OrderStatus.PICKED_UP, REST_LAT, REST_LNG, REST_LAT, REST_LNG, null, CUST_LNG));
        assertNull(etaCalculator.calculateEtaMinutes(OrderStatus.ACCEPTED, REST_LAT, REST_LNG, null, REST_LNG, CUST_LAT, CUST_LNG));
    }

    @Test
    void calculatesPickedUpEtaFromRiderToCustomer() {
        double straightKm = distanceCalculator.distanceKm(REST_LAT, REST_LNG, CUST_LAT, CUST_LNG);
        int expected = Math.max(1, (int) Math.ceil((straightKm * 1.3 / 25.0) * 60.0));

        Integer eta = etaCalculator.calculateEtaMinutes(
                OrderStatus.PICKED_UP,
                REST_LAT, REST_LNG,
                REST_LAT, REST_LNG,
                CUST_LAT, CUST_LNG
        );

        assertEquals(expected, eta);
    }

    @Test
    void clampsMinimumEtaToOneMinuteWhilePickedUp() {
        Integer eta = etaCalculator.calculateEtaMinutes(
                OrderStatus.PICKED_UP,
                CUST_LAT, CUST_LNG,
                REST_LAT, REST_LNG,
                CUST_LAT, CUST_LNG
        );

        assertEquals(1, eta);
    }

    @Test
    void includesRiderToRestaurantLegBeforePickup() {
        BigDecimal farRiderLat = new BigDecimal("12.9600000");
        BigDecimal farRiderLng = new BigDecimal("77.5800000");

        Integer acceptedEta = etaCalculator.calculateEtaMinutes(
                OrderStatus.ACCEPTED,
                farRiderLat, farRiderLng,
                REST_LAT, REST_LNG,
                CUST_LAT, CUST_LNG
        );
        Integer readyEta = etaCalculator.calculateEtaMinutes(
                OrderStatus.READY_FOR_PICKUP,
                farRiderLat, farRiderLng,
                REST_LAT, REST_LNG,
                CUST_LAT, CUST_LNG
        );
        Integer atRestaurantEta = etaCalculator.calculateEtaMinutes(
                OrderStatus.PICKED_UP,
                REST_LAT, REST_LNG,
                REST_LAT, REST_LNG,
                CUST_LAT, CUST_LNG
        );

        assertEquals(acceptedEta, readyEta);
        assertTrue(acceptedEta > atRestaurantEta);
    }

    @Test
    void rejectsNonPositiveConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new EtaCalculator(distanceCalculator, 0, 25.0));
        assertThrows(IllegalArgumentException.class, () -> new EtaCalculator(distanceCalculator, 1.3, -10.0));
    }
}
