package org.example.fooddeliverybackend.dto;

import java.math.BigDecimal;

public record MenuItemResponse(
        Long id,
        Long restaurantId,
        String name,
        BigDecimal price,
        boolean available
) {
}
