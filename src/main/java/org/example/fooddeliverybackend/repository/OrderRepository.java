package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByRestaurantIdAndStatusAndPaymentStatusOrderByPlacedAtAsc(
            Long restaurantId,
            OrderStatus status,
            PaymentStatus paymentStatus
    );

    boolean existsByRiderIdAndStatusIn(Long riderId, Collection<OrderStatus> statuses);
}
