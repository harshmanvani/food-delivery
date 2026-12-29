package org.example.fooddeliverybackend.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RiderAssignmentServiceTest {

    @Mock
    private RiderRepository riderRepository;

    @Mock
    private RiderRequestRepository riderRequestRepository;

    @Mock
    private OrderRepository orderRepository;

    private RiderAssignmentService service;

    private Order acceptedOrder;

    @BeforeEach
    void setUp() {
        service = new RiderAssignmentService(
                riderRepository,
                riderRequestRepository,
                orderRepository,
                new DistanceCalculator()
        );

        Restaurant restaurant = Restaurant.builder()
                .id(1L)
                .name("Spice Garden")
                .latitude(new BigDecimal("12.9715987"))
                .longitude(new BigDecimal("77.5945627"))
                .build();

        acceptedOrder = Order.builder()
                .id(100L)
                .restaurant(restaurant)
                .status(OrderStatus.ACCEPTED)
                .riderId(null)
                .build();
    }

    @Test
    void selectsNearestEligibleRider() {
        RiderCandidateProjection far = candidate(10L, "12.9698196", "77.7499721");
        RiderCandidateProjection near = candidate(4L, "12.9730000", "77.5960000");
        Rider nearRider = Rider.builder().id(4L).name("Arjun").online(true).build();

        when(riderRequestRepository.findByOrderIdAndStatus(100L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());
        when(riderRepository.findEligibleCandidates(100L)).thenReturn(List.of(far, near));
        when(riderRepository.lockOnlineRiderSkipLocked(4L)).thenReturn(Optional.of(nearRider));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(riderRequestRepository.existsByRiderIdAndStatus(4L, RiderRequestStatus.PENDING))
                .thenReturn(false);
        when(riderRequestRepository.existsByOrderIdAndRiderId(100L, 4L))
                .thenReturn(false);
        when(riderRequestRepository.saveAndFlush(any(RiderRequest.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        Optional<RiderRequest> result = service.assignRiderForOrder(acceptedOrder);

        assertTrue(result.isPresent());
        assertEquals(4L, result.get().getRider().getId());
        assertEquals(100L, result.get().getOrder().getId());
        assertEquals(RiderRequestStatus.PENDING, result.get().getStatus());
        verify(riderRepository, never()).lockOnlineRiderSkipLocked(10L);
    }

    @Test
    void breaksDistanceTieByLowerRiderId() {
        RiderCandidateProjection higherId = candidate(9L, "12.9730000", "77.5960000");
        RiderCandidateProjection lowerId = candidate(5L, "12.9730000", "77.5960000");
        Rider lowerIdRider = Rider.builder().id(5L).name("Sneha").online(true).build();

        when(riderRequestRepository.findByOrderIdAndStatus(100L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());
        when(riderRepository.findEligibleCandidates(100L)).thenReturn(List.of(higherId, lowerId));
        when(riderRepository.lockOnlineRiderSkipLocked(5L)).thenReturn(Optional.of(lowerIdRider));
        when(orderRepository.existsByRiderIdAndStatusIn(5L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(riderRequestRepository.existsByRiderIdAndStatus(5L, RiderRequestStatus.PENDING))
                .thenReturn(false);
        when(riderRequestRepository.existsByOrderIdAndRiderId(100L, 5L))
                .thenReturn(false);
        when(riderRequestRepository.saveAndFlush(any(RiderRequest.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        Optional<RiderRequest> result = service.assignRiderForOrder(acceptedOrder);

        assertTrue(result.isPresent());
        assertEquals(5L, result.get().getRider().getId());
    }

    @Test
    void skipsLockedNearestRiderAndPicksNextNearest() {
        RiderCandidateProjection near = candidate(4L, "12.9730000", "77.5960000");
        RiderCandidateProjection secondNear = candidate(5L, "12.9702000", "77.5985000");
        Rider secondRider = Rider.builder().id(5L).name("Sneha").online(true).build();

        when(riderRequestRepository.findByOrderIdAndStatus(100L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());
        when(riderRepository.findEligibleCandidates(100L)).thenReturn(List.of(near, secondNear));
        when(riderRepository.lockOnlineRiderSkipLocked(4L)).thenReturn(Optional.empty());
        when(riderRepository.lockOnlineRiderSkipLocked(5L)).thenReturn(Optional.of(secondRider));
        when(orderRepository.existsByRiderIdAndStatusIn(5L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(riderRequestRepository.existsByRiderIdAndStatus(5L, RiderRequestStatus.PENDING))
                .thenReturn(false);
        when(riderRequestRepository.existsByOrderIdAndRiderId(100L, 5L))
                .thenReturn(false);
        when(riderRequestRepository.saveAndFlush(any(RiderRequest.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        Optional<RiderRequest> result = service.assignRiderForOrder(acceptedOrder);

        assertTrue(result.isPresent());
        assertEquals(5L, result.get().getRider().getId());
    }

    @Test
    void skipsRiderWhoBecameIneligibleBeforeLock() {
        RiderCandidateProjection near = candidate(4L, "12.9730000", "77.5960000");
        RiderCandidateProjection secondNear = candidate(5L, "12.9702000", "77.5985000");
        Rider nearRider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Rider secondRider = Rider.builder().id(5L).name("Sneha").online(true).build();

        when(riderRequestRepository.findByOrderIdAndStatus(100L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());
        when(riderRepository.findEligibleCandidates(100L)).thenReturn(List.of(near, secondNear));
        when(riderRepository.lockOnlineRiderSkipLocked(4L)).thenReturn(Optional.of(nearRider));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(true);
        when(riderRepository.lockOnlineRiderSkipLocked(5L)).thenReturn(Optional.of(secondRider));
        when(orderRepository.existsByRiderIdAndStatusIn(5L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(riderRequestRepository.existsByRiderIdAndStatus(5L, RiderRequestStatus.PENDING))
                .thenReturn(false);
        when(riderRequestRepository.existsByOrderIdAndRiderId(100L, 5L))
                .thenReturn(false);
        when(riderRequestRepository.saveAndFlush(any(RiderRequest.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        Optional<RiderRequest> result = service.assignRiderForOrder(acceptedOrder);

        assertTrue(result.isPresent());
        assertEquals(5L, result.get().getRider().getId());
    }

    @Test
    void returnsEmptyWhenNoEligibleRiderExists() {
        when(riderRequestRepository.findByOrderIdAndStatus(100L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());
        when(riderRepository.findEligibleCandidates(100L)).thenReturn(List.of());

        Optional<RiderRequest> result = service.assignRiderForOrder(acceptedOrder);

        assertTrue(result.isEmpty());
        verify(riderRequestRepository, never()).saveAndFlush(any());
    }

    @Test
    void returnsExistingPendingRequestWithoutCreatingDuplicate() {
        RiderRequest existing = RiderRequest.builder()
                .id(1L)
                .order(acceptedOrder)
                .status(RiderRequestStatus.PENDING)
                .build();
        when(riderRequestRepository.findByOrderIdAndStatus(100L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.of(existing));

        Optional<RiderRequest> result = service.assignRiderForOrder(acceptedOrder);

        assertTrue(result.isPresent());
        assertEquals(1L, result.get().getId());
        verify(riderRepository, never()).findEligibleCandidates(any());
    }

    @Test
    void returnsEmptyWhenOrderNotAcceptedOrAlreadyAssigned() {
        Order placedOrder = Order.builder().id(101L).status(OrderStatus.PLACED).build();
        assertTrue(service.assignRiderForOrder(placedOrder).isEmpty());

        Order assignedOrder = Order.builder().id(102L).status(OrderStatus.ACCEPTED).riderId(7L).build();
        assertTrue(service.assignRiderForOrder(assignedOrder).isEmpty());
    }

    @Test
    void retriesWaitingOrdersAndSkipsUnassignableOne() {
        Order unassignable = Order.builder()
                .id(101L)
                .restaurant(acceptedOrder.getRestaurant())
                .status(OrderStatus.ACCEPTED)
                .riderId(null)
                .build();
        Order assignable = Order.builder()
                .id(102L)
                .restaurant(acceptedOrder.getRestaurant())
                .status(OrderStatus.READY_FOR_PICKUP)
                .riderId(null)
                .build();
        RiderCandidateProjection near = candidate(4L, "12.9730000", "77.5960000");
        Rider nearRider = Rider.builder().id(4L).name("Arjun").online(true).build();

        when(orderRepository.findWaitingOrders()).thenReturn(List.of(unassignable, assignable));
        when(riderRequestRepository.findByOrderIdAndStatus(101L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());
        when(riderRepository.findEligibleCandidates(101L)).thenReturn(List.of());
        when(riderRequestRepository.findByOrderIdAndStatus(102L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());
        when(riderRepository.findEligibleCandidates(102L)).thenReturn(List.of(near));
        when(riderRepository.lockOnlineRiderSkipLocked(4L)).thenReturn(Optional.of(nearRider));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(riderRequestRepository.existsByRiderIdAndStatus(4L, RiderRequestStatus.PENDING))
                .thenReturn(false);
        when(riderRequestRepository.existsByOrderIdAndRiderId(102L, 4L))
                .thenReturn(false);
        when(riderRequestRepository.saveAndFlush(any(RiderRequest.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        int assigned = service.assignWaitingOrders();

        assertEquals(1, assigned);
    }

    @Test
    void reportsClearAssignmentStates() {
        Order assigned = Order.builder().id(1L).status(OrderStatus.ACCEPTED).riderId(4L).build();
        assertEquals(
                RiderAssignmentService.AssignmentStatus.ASSIGNED,
                service.getAssignmentInfo(assigned, false).status()
        );

        Order offered = Order.builder().id(2L).status(OrderStatus.ACCEPTED).riderId(null).build();
        when(riderRequestRepository.findByOrderIdAndStatus(2L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.of(RiderRequest.builder().id(9L).build()));
        assertEquals(
                RiderAssignmentService.AssignmentStatus.OFFERED,
                service.getAssignmentInfo(offered, true).status()
        );

        Order waiting = Order.builder().id(3L).status(OrderStatus.READY_FOR_PICKUP).riderId(null).build();
        when(riderRequestRepository.findByOrderIdAndStatus(3L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());
        RiderAssignmentService.AssignmentInfo waitingInfo = service.getAssignmentInfo(waiting, false);
        assertEquals(RiderAssignmentService.AssignmentStatus.WAITING_FOR_RIDER, waitingInfo.status());
        assertTrue(waitingInfo.message().contains("busy"));

        Order placed = Order.builder().id(4L).status(OrderStatus.PLACED).riderId(null).build();
        assertEquals(
                RiderAssignmentService.AssignmentStatus.NOT_STARTED,
                service.getAssignmentInfo(placed, false).status()
        );
    }

    @Test
    void reportsDeliveredMessageWhenDeliveredOrderHasRider() {
        Order delivered = Order.builder().id(5L).status(OrderStatus.DELIVERED).riderId(4L).build();

        RiderAssignmentService.AssignmentInfo customerInfo = service.getAssignmentInfo(delivered, false);
        assertEquals(RiderAssignmentService.AssignmentStatus.ASSIGNED, customerInfo.status());
        assertEquals("Your order has been delivered.", customerInfo.message());

        RiderAssignmentService.AssignmentInfo restaurantInfo = service.getAssignmentInfo(delivered, true);
        assertEquals(RiderAssignmentService.AssignmentStatus.ASSIGNED, restaurantInfo.status());
        assertEquals("Order has been delivered.", restaurantInfo.message());
    }

    @Test
    void reportsPickedUpMessageWhenPickedUpOrderHasRider() {
        Order pickedUp = Order.builder().id(6L).status(OrderStatus.PICKED_UP).riderId(4L).build();

        RiderAssignmentService.AssignmentInfo customerInfo = service.getAssignmentInfo(pickedUp, false);
        assertEquals(RiderAssignmentService.AssignmentStatus.ASSIGNED, customerInfo.status());
        assertEquals("Your order has been picked up and is on the way.", customerInfo.message());

        RiderAssignmentService.AssignmentInfo restaurantInfo = service.getAssignmentInfo(pickedUp, true);
        assertEquals(RiderAssignmentService.AssignmentStatus.ASSIGNED, restaurantInfo.status());
        assertEquals("Rider has picked up this order.", restaurantInfo.message());
    }

    private RiderCandidateProjection candidate(Long id, String lat, String lng) {
        return new RiderCandidateProjection() {
            @Override
            public Long getRiderId() {
                return id;
            }

            @Override
            public BigDecimal getLatitude() {
                return new BigDecimal(lat);
            }

            @Override
            public BigDecimal getLongitude() {
                return new BigDecimal(lng);
            }
        };
    }
}
