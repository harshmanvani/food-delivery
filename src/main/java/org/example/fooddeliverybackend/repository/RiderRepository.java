package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.Rider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface RiderRepository extends JpaRepository<Rider, Long> {

    interface RiderCandidateProjection {
        Long getRiderId();
        BigDecimal getLatitude();
        BigDecimal getLongitude();
    }

    @Query(value = """
            SELECT r.id AS riderId,
                   rl.latitude AS latitude,
                   rl.longitude AS longitude
            FROM riders r
            INNER JOIN rider_locations rl ON rl.rider_id = r.id
            WHERE r.is_online = TRUE
              AND NOT EXISTS (
                  SELECT 1
                  FROM orders o
                  WHERE o.rider_id = r.id
                    AND o.status IN ('ACCEPTED', 'READY_FOR_PICKUP', 'PICKED_UP')
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM rider_requests rr_pending
                  WHERE rr_pending.rider_id = r.id
                    AND rr_pending.status = 'PENDING'
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM rider_requests rr_order
                  WHERE rr_order.order_id = :orderId
                    AND rr_order.rider_id = r.id
              )
            ORDER BY r.id ASC
            """, nativeQuery = true)
    List<RiderCandidateProjection> findEligibleCandidates(@Param("orderId") Long orderId);

    @Query(value = """
            SELECT *
            FROM riders
            WHERE id = :riderId
              AND is_online = TRUE
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<Rider> lockOnlineRiderSkipLocked(@Param("riderId") Long riderId);
}
