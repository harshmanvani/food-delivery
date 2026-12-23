package org.example.fooddeliverybackend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.PaymentStatus;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderActionResponse {

    private Long orderId;
    private OrderStatus status;
    private PaymentStatus paymentStatus;
}
