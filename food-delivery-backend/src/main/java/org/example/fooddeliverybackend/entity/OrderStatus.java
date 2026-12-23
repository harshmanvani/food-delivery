package org.example.fooddeliverybackend.entity;

public enum OrderStatus {
    PAYMENT_PENDING,
    PLACED,
    ACCEPTED,
    REJECTED,
    CANCELLED,
    FAILED,
    READY_FOR_PICKUP,
    PICKED_UP,
    DELIVERED
}
