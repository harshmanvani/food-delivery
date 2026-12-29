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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RiderAssignmentService {

    public enum AssignmentStatus {
        NOT_STARTED,
        WAITING_FOR_RIDER,
        OFFERED,
        ASSIGNED
    }

    public record AssignmentInfo(AssignmentStatus status, String message) {}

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
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<RiderRequest> assignRiderForOrder(Order order) {
        if (order == null
                || (order.getStatus() != OrderStatus.ACCEPTED && order.getStatus() != OrderStatus.READY_FOR_PICKUP)
                || order.getRiderId() != null) {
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

    /**
     * Retries rider assignment for all waiting orders (oldest first).
     * Also runs periodically so no accepted/ready order waits forever.
     */
    @Scheduled(fixedDelay = 15000)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int assignWaitingOrders() {
        List<Order> waitingOrders = orderRepository.findWaitingOrders();
        int assignedCount = 0;

        for (Order order : waitingOrders) {
            if (assignRiderForOrder(order).isPresent()) {
                assignedCount++;
            }
        }
        return assignedCount;
    }

    @Transactional(readOnly = true)
    public AssignmentInfo getAssignmentInfo(Order order, boolean forRestaurant) {
        if (order.getRiderId() != null) {
            if (order.getStatus() == OrderStatus.DELIVERED) {
                return new AssignmentInfo(
                        AssignmentStatus.ASSIGNED,
                        forRestaurant ? "Order has been delivered." : "Your order has been delivered."
                );
            }
            if (order.getStatus() == OrderStatus.PICKED_UP) {
                return new AssignmentInfo(
                        AssignmentStatus.ASSIGNED,
                        forRestaurant ? "Rider has picked up this order." : "Your order has been picked up and is on the way."
                );
            }
            return new AssignmentInfo(
                    AssignmentStatus.ASSIGNED,
                    forRestaurant ? "Rider assigned to pick up this order." : "A rider has been assigned to your order."
            );
        }

        if (order.getStatus() == OrderStatus.ACCEPTED || order.getStatus() == OrderStatus.READY_FOR_PICKUP) {
            boolean hasPendingOffer = riderRequestRepository
                    .findByOrderIdAndStatus(order.getId(), RiderRequestStatus.PENDING)
                    .isPresent();

            if (hasPendingOffer) {
                return new AssignmentInfo(
                        AssignmentStatus.OFFERED,
                        forRestaurant
                                ? "Offer sent to a nearby rider — waiting for confirmation."
                                : "Finding a rider for your order — waiting for rider confirmation."
                );
            }
            return new AssignmentInfo(
                    AssignmentStatus.WAITING_FOR_RIDER,
                    forRestaurant
                            ? "Waiting for a rider — keep preparing. We will auto-assign the next free rider."
                            : "All nearby riders are currently busy. Your order is safe and we are searching for the next available rider."
            );
        }

        return new AssignmentInfo(AssignmentStatus.NOT_STARTED, null);
    }

    private boolean isStillEligible(Long orderId, Long riderId) {
        return !orderRepository.existsByRiderIdAndStatusIn(riderId, ACTIVE_ORDER_STATUSES)
                && !riderRequestRepository.existsByRiderIdAndStatus(riderId, RiderRequestStatus.PENDING)
                && !riderRequestRepository.existsByOrderIdAndRiderId(orderId, riderId);
    }
}
