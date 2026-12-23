package org.example.fooddeliverybackend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.example.fooddeliverybackend.entity.OrderStatus;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlaceOrderResponse {

    private Long orderId;
    private OrderStatus status;
    private BigDecimal totalAmount;
}
