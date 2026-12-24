package org.example.fooddeliverybackend.service;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.Restaurant;
import org.example.fooddeliverybackend.entity.Rider;
import org.example.fooddeliverybackend.entity.RiderRequest;
import org.example.fooddeliverybackend.entity.RiderRequestStatus;
import org.example.fooddeliverybackend.repository.OrderRepository;
import org.example.fooddeliverybackend.repository.RiderRepository;
import org.example.fooddeliverybackend.repository.RiderRepository.RiderCandidateProjection;
import org.example.fooddeliverybackend.repository.RiderRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RiderAssignmentService {

    public static final Set<OrderStatus> ACTIVE_ORDER_STATUSES = EnumSet.of(
            OrderStatus.ACCEPTED,
            OrderStatus.READY_FOR_PICKUP,
            OrderStatus.PICKED_UP
    );

    private final RiderRepository riderRepository;
    private final RiderRequestRepository riderRequestRepository;
    private final OrderRepository orderRepository;
    private final DistanceCalculator distanceCalculator;

    /**
     * Selects the nearest eligible online rider for an accepted order and creates a PENDING offer.
     * Returns empty if the order is already assigned/pending or if no eligible rider is available.
     */
    @Transactional
    public Optional<RiderRequest> assignRiderForOrder(Order order) {
        if (order == null || order.getStatus() != OrderStatus.ACCEPTED || order.getRiderId() != null) {
            return Optional.empty();
        }

        Optional<RiderRequest> existingPending =
                riderRequestRepository.findByOrderIdAndStatus(order.getId(), RiderRequestStatus.PENDING);
        if (existingPending.isPresent()) {
            return existingPending;
        }

        Restaurant restaurant = order.getRestaurant();
        List<RiderCandidateProjection> candidates = riderRepository.findEligibleCandidates(order.getId());
        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        List<RiderCandidateProjection> sortedCandidates = candidates.stream()
                .sorted(Comparator
                        .comparingDouble((RiderCandidateProjection c) -> distanceCalculator.distanceKm(
                                restaurant.getLatitude(),
                                restaurant.getLongitude(),
                                c.getLatitude(),
                                c.getLongitude()))
                        .thenComparing(RiderCandidateProjection::getRiderId))
                .toList();

        for (RiderCandidateProjection candidate : sortedCandidates) {
            Optional<Rider> lockedRider = riderRepository.lockOnlineRiderSkipLocked(candidate.getRiderId());
            if (lockedRider.isEmpty()) {
                continue;
            }

            Rider rider = lockedRider.get();
            if (!isStillEligible(order.getId(), rider.getId())) {
                continue;
            }

            RiderRequest request = RiderRequest.builder()
                    .order(order)
                    .rider(rider)
                    .status(RiderRequestStatus.PENDING)
                    .build();

            return Optional.of(riderRequestRepository.saveAndFlush(request));
        }

        return Optional.empty();
    }

    private boolean isStillEligible(Long orderId, Long riderId) {
        return !orderRepository.existsByRiderIdAndStatusIn(riderId, ACTIVE_ORDER_STATUSES)
                && !riderRequestRepository.existsByRiderIdAndStatus(riderId, RiderRequestStatus.PENDING)
                && !riderRequestRepository.existsByOrderIdAndRiderId(orderId, riderId);
    }
}
