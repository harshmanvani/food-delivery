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
        SELECT r.id AS riderId, rl.latitude, rl.longitude
        FROM riders r
        JOIN rider_locations rl ON rl.rider_id = r.id
        WHERE r.is_online = TRUE
          AND NOT EXISTS (
              SELECT 1 FROM orders o
              WHERE o.rider_id = r.id
                AND o.status IN ('ACCEPTED', 'READY_FOR_PICKUP', 'PICKED_UP')
          )
          AND NOT EXISTS (
              SELECT 1 FROM rider_requests rr
              WHERE rr.rider_id = r.id
                AND (rr.status = 'PENDING' OR rr.order_id = :orderId)
          )
        ORDER BY r.id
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

    @Query(value = "SELECT * FROM riders WHERE id = :riderId FOR UPDATE", nativeQuery = true)
    Optional<Rider> findByIdForUpdate(@Param("riderId") Long riderId);
}
