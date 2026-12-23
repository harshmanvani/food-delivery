package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.entity.OrderItem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Component
public class OrderPricingCalculator {

    private final BigDecimal deliveryFee;
    private final BigDecimal platformFee;
    private final BigDecimal taxRate;

    public OrderPricingCalculator(
            @Value("${app.pricing.delivery-fee:40.00}") BigDecimal deliveryFee,
            @Value("${app.pricing.platform-fee:5.00}") BigDecimal platformFee,
            @Value("${app.pricing.tax-rate:0.05}") BigDecimal taxRate
    ) {
        this.deliveryFee = deliveryFee.setScale(2, RoundingMode.HALF_UP);
        this.platformFee = platformFee.setScale(2, RoundingMode.HALF_UP);
        this.taxRate = taxRate;
    }

    public PriceBreakdown calculate(List<OrderItem> items) {
        BigDecimal itemTotal = BigDecimal.ZERO;

        for (OrderItem item : items) {
            BigDecimal lineTotal = item.getUnitPrice()
                    .multiply(BigDecimal.valueOf(item.getQuantity()));
            itemTotal = itemTotal.add(lineTotal);
        }

        itemTotal = itemTotal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal taxAmount = itemTotal.multiply(taxRate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalAmount = itemTotal
                .add(deliveryFee)
                .add(platformFee)
                .add(taxAmount)
                .setScale(2, RoundingMode.HALF_UP);

        return new PriceBreakdown(itemTotal, deliveryFee, platformFee, taxAmount, totalAmount);
    }

    public record PriceBreakdown(
            BigDecimal itemTotal,
            BigDecimal deliveryFee,
            BigDecimal platformFee,
            BigDecimal taxAmount,
            BigDecimal totalAmount
    ) {
    }
}
