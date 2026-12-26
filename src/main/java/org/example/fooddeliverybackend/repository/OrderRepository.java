package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByRestaurantIdAndStatusAndPaymentStatusOrderByPlacedAtAsc(
            Long restaurantId,
            OrderStatus status,
            PaymentStatus paymentStatus
    );

    boolean existsByRiderIdAndStatusIn(Long riderId, Collection<OrderStatus> statuses);

    Optional<Order> findFirstByRiderIdAndStatusIn(Long riderId, Collection<OrderStatus> statuses);

    @Query(value = "SELECT * FROM orders WHERE id = :orderId FOR UPDATE", nativeQuery = true)
    Optional<Order> findByIdForUpdate(@Param("orderId") Long orderId);

    @Query(value = """
            SELECT o.*
            FROM orders o
            WHERE o.status IN ('ACCEPTED', 'READY_FOR_PICKUP')
              AND o.rider_id IS NULL
              AND NOT EXISTS (
                  SELECT 1
                  FROM rider_requests rr
                  WHERE rr.order_id = o.id
                    AND rr.status = 'PENDING'
              )
            ORDER BY o.placed_at ASC, o.id ASC
            """, nativeQuery = true)
    List<Order> findWaitingOrders();
}
