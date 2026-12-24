package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {
}
