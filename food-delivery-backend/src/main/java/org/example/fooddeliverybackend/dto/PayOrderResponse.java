package org.example.fooddeliverybackend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.PaymentStatus;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayOrderResponse {

    private Long orderId;
    private Long paymentId;
    private OrderStatus status;
    private PaymentStatus paymentStatus;
    private String providerReference;
    private String message;
}
