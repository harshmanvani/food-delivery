package org.example.fooddeliverybackend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.example.fooddeliverybackend.entity.OrderStatus;

import java.math.BigDecimal;
import java.util.List;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RestaurantOrderResponse {

    private Long orderId;
    private OrderStatus status;
    private List<ItemSummary> items;

    public record ItemSummary(Long menuItemId, String name, Integer quantity, BigDecimal unitPrice) {
    }
}
