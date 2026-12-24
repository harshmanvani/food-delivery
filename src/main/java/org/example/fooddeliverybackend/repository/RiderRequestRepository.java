package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.RiderRequest;
import org.example.fooddeliverybackend.entity.RiderRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RiderRequestRepository extends JpaRepository<RiderRequest, Long> {

    boolean existsByOrderIdAndRiderId(Long orderId, Long riderId);

    boolean existsByRiderIdAndStatus(Long riderId, RiderRequestStatus status);

    Optional<RiderRequest> findByOrderIdAndStatus(Long orderId, RiderRequestStatus status);

    Optional<RiderRequest> findByRiderIdAndStatus(Long riderId, RiderRequestStatus status);
}
