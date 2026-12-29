package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.RiderLocation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiderLocationRepository extends JpaRepository<RiderLocation, Long> {
}
