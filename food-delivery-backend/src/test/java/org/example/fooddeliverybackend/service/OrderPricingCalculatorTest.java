package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.entity.OrderItem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderPricingCalculatorTest {

    private final OrderPricingCalculator calculator = new OrderPricingCalculator(
            new BigDecimal("40.00"),
            new BigDecimal("5.00"),
            new BigDecimal("0.05")
    );

    @Test
    void calculatesTotalForSingleItem() {
        OrderItem item = OrderItem.builder()
                .unitPrice(new BigDecimal("260.00"))
                .quantity(1)
                .build();

        OrderPricingCalculator.PriceBreakdown result = calculator.calculate(List.of(item));

        assertEquals(new BigDecimal("260.00"), result.itemTotal());
        assertEquals(new BigDecimal("40.00"), result.deliveryFee());
        assertEquals(new BigDecimal("5.00"), result.platformFee());
        assertEquals(new BigDecimal("13.00"), result.taxAmount());
        assertEquals(new BigDecimal("318.00"), result.totalAmount());
    }

    @Test
    void calculatesTotalForMultipleItemsAndQuantities() {
        OrderItem biryani = OrderItem.builder()
                .unitPrice(new BigDecimal("320.00"))
                .quantity(2)
                .build();
        OrderItem naan = OrderItem.builder()
                .unitPrice(new BigDecimal("60.00"))
                .quantity(3)
                .build();

        OrderPricingCalculator.PriceBreakdown result = calculator.calculate(List.of(biryani, naan));

        assertEquals(new BigDecimal("820.00"), result.itemTotal());
        assertEquals(new BigDecimal("41.00"), result.taxAmount());
        assertEquals(new BigDecimal("906.00"), result.totalAmount());
    }

    @Test
    void roundsTaxHalfUpToTwoDecimalPlaces() {
        OrderItem item = OrderItem.builder()
                .unitPrice(new BigDecimal("99.90"))
                .quantity(1)
                .build();

        OrderPricingCalculator.PriceBreakdown result = calculator.calculate(List.of(item));

        assertEquals(new BigDecimal("99.90"), result.itemTotal());
        assertEquals(new BigDecimal("5.00"), result.taxAmount());
        assertEquals(new BigDecimal("149.90"), result.totalAmount());
    }

    @Test
    void supportsZeroFeesAndZeroTax() {
        OrderPricingCalculator freeCalculator = new OrderPricingCalculator(
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO
        );
        OrderItem item = OrderItem.builder()
                .unitPrice(new BigDecimal("110.00"))
                .quantity(2)
                .build();

        OrderPricingCalculator.PriceBreakdown result = freeCalculator.calculate(List.of(item));

        assertEquals(new BigDecimal("220.00"), result.itemTotal());
        assertEquals(new BigDecimal("0.00"), result.deliveryFee());
        assertEquals(new BigDecimal("0.00"), result.platformFee());
        assertEquals(new BigDecimal("0.00"), result.taxAmount());
        assertEquals(new BigDecimal("220.00"), result.totalAmount());
    }
}
