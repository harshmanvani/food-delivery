package org.example.fooddeliverybackend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.example.fooddeliverybackend.service.RiderAssignmentService.AssignmentStatus;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderActionResponse {

    private Long orderId;
    private OrderStatus status;
    private PaymentStatus paymentStatus;
    private AssignmentStatus riderAssignmentStatus;
    private String message;

    public OrderActionResponse(Long orderId, OrderStatus status, PaymentStatus paymentStatus) {
        this(orderId, status, paymentStatus, null, null);
    }
}
