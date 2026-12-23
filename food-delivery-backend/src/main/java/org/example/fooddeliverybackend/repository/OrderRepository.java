package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, Long> {
}
