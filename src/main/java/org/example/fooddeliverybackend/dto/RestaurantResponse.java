package org.example.fooddeliverybackend.dto;

import java.math.BigDecimal;

public record RestaurantResponse(
        Long id,
        String name,
        BigDecimal latitude,
        BigDecimal longitude
) {
}
