package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.MenuItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {
    List<MenuItem> findByRestaurantIdOrderByIdAsc(Long restaurantId);
}
