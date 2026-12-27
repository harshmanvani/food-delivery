package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.dto.TrackingDtos.OrderStatusChangedEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.RiderLocationChangedEvent;
import org.example.fooddeliverybackend.entity.Customer;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.OrderStatusHistory;
import org.example.fooddeliverybackend.entity.Restaurant;
import org.example.fooddeliverybackend.entity.Rider;
import org.example.fooddeliverybackend.entity.RiderLocation;
import org.example.fooddeliverybackend.entity.RiderRequest;
import org.example.fooddeliverybackend.entity.RiderRequestStatus;
import org.example.fooddeliverybackend.exception.BadRequestException;
import org.example.fooddeliverybackend.exception.ConflictException;
import org.example.fooddeliverybackend.exception.ForbiddenException;
import org.example.fooddeliverybackend.exception.ResourceNotFoundException;
import org.example.fooddeliverybackend.repository.OrderRepository;
import org.example.fooddeliverybackend.repository.OrderStatusHistoryRepository;
import org.example.fooddeliverybackend.repository.RiderLocationRepository;
import org.example.fooddeliverybackend.repository.RiderRepository;
import org.example.fooddeliverybackend.repository.RiderRequestRepository;
import org.example.fooddeliverybackend.service.RiderService.RiderActiveOrderResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderLocationResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderOrderResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderRequestActionResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderRequestResponse;
import org.example.fooddeliverybackend.service.RiderService.RiderStatusResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RiderServiceTest {

    @Mock
    private RiderRepository riderRepository;

    @Mock
    private RiderLocationRepository riderLocationRepository;

    @Mock
    private RiderRequestRepository riderRequestRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;

    @Mock
    private OrderStateMachine stateMachine;

    @Mock
    private RiderAssignmentService riderAssignmentService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private RiderService riderService;

    @Test
    void rejectsNullOnlineStatus() {
        assertThrows(BadRequestException.class, () -> riderService.updateStatus(4L, null));
        verify(riderRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void throwsNotFoundWhenRiderDoesNotExist() {
        when(riderRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> riderService.updateStatus(999L, true));
    }

    @Test
    void goesOnlineSuccessfully() {
        Rider rider = Rider.builder().id(1L).name("Vikram").online(false).build();
        when(riderRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rider));

        RiderStatusResponse response = riderService.updateStatus(1L, true);

        assertTrue(response.online());
        assertTrue(rider.isOnline());
        InOrder inOrder = inOrder(riderRepository, riderAssignmentService);
        inOrder.verify(riderRepository).saveAndFlush(rider);
        inOrder.verify(riderAssignmentService).assignWaitingOrders();
    }

    @Test
    void blocksGoingOfflineWithActiveOrder() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(true);

        assertThrows(ConflictException.class, () -> riderService.updateStatus(4L, false));
        assertTrue(rider.isOnline());
        verify(riderRequestRepository, never()).findByRiderIdAndStatus(any(), any());
    }

    @Test
    void expiresPendingOfferAndReassignsWhenGoingOffline() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Order order = Order.builder().id(100L).status(OrderStatus.ACCEPTED).build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .order(order)
                .rider(rider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(riderRequestRepository.findByRiderIdAndStatus(4L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.of(pending));

        RiderStatusResponse response = riderService.updateStatus(4L, false);

        assertFalse(response.online());
        assertEquals(RiderRequestStatus.EXPIRED, pending.getStatus());

        InOrder inOrder = inOrder(riderRepository, riderRequestRepository, riderAssignmentService);
        inOrder.verify(riderRepository).saveAndFlush(rider);
        inOrder.verify(riderRequestRepository).saveAndFlush(pending);
        inOrder.verify(riderAssignmentService).assignRiderForOrder(order);
    }

    @Test
    void goesOfflineCleanlyWithNoPendingOffer() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(riderRequestRepository.findByRiderIdAndStatus(4L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());

        RiderStatusResponse response = riderService.updateStatus(4L, false);

        assertFalse(response.online());
        verify(riderAssignmentService, never()).assignRiderForOrder(any());
    }

    @Test
    void returnsPendingRequestForRider() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Restaurant restaurant = Restaurant.builder().id(1L).name("Spice Garden").build();
        Order order = Order.builder()
                .id(100L)
                .restaurant(restaurant)
                .deliveryAddress("MG Road")
                .totalAmount(new BigDecimal("350.00"))
                .status(OrderStatus.ACCEPTED)
                .build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .order(order)
                .rider(rider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.existsById(4L)).thenReturn(true);
        when(riderRequestRepository.findByRiderIdAndStatus(4L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.of(pending));

        List<RiderRequestResponse> result = riderService.getPendingRequests(4L);

        assertEquals(1, result.size());
        assertEquals(10L, result.get(0).requestId());
        assertEquals(100L, result.get(0).orderId());
        assertEquals("Spice Garden", result.get(0).restaurantName());
        assertEquals(RiderRequestStatus.PENDING, result.get(0).status());
    }

    @Test
    void returnsEmptyListWhenNoPendingRequest() {
        when(riderRepository.existsById(4L)).thenReturn(true);
        when(riderRequestRepository.findByRiderIdAndStatus(4L, RiderRequestStatus.PENDING))
                .thenReturn(Optional.empty());

        assertTrue(riderService.getPendingRequests(4L).isEmpty());
    }

    @Test
    void throwsNotFoundWhenListingRequestsForMissingRider() {
        when(riderRepository.existsById(999L)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () -> riderService.getPendingRequests(999L));
    }

    @Test
    void acceptsPendingRequestAndAssignsOrder() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Order order = Order.builder().id(100L).status(OrderStatus.ACCEPTED).riderId(null).build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .order(order)
                .rider(rider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderRequestRepository.findById(10L)).thenReturn(Optional.of(pending));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        RiderRequestActionResponse response = riderService.acceptRequest(4L, 10L);

        assertEquals(RiderRequestStatus.ACCEPTED, response.requestStatus());
        assertEquals(4L, order.getRiderId());
        assertEquals(OrderStatus.ACCEPTED, response.orderStatus());
        assertNull(response.nextOfferedRiderId());

        InOrder inOrder = inOrder(riderRepository, orderRepository, riderRequestRepository);
        inOrder.verify(riderRepository).findByIdForUpdate(4L);
        inOrder.verify(orderRepository).findByIdForUpdate(100L);
        inOrder.verify(riderRequestRepository).saveAndFlush(pending);
        inOrder.verify(orderRepository).saveAndFlush(order);
    }

    @Test
    void acceptsPendingRequestWhenOrderAlreadyReadyForPickup() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Order order = Order.builder().id(100L).status(OrderStatus.READY_FOR_PICKUP).riderId(null).build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .order(order)
                .rider(rider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderRequestRepository.findById(10L)).thenReturn(Optional.of(pending));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(false);
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        RiderRequestActionResponse response = riderService.acceptRequest(4L, 10L);

        assertEquals(RiderRequestStatus.ACCEPTED, response.requestStatus());
        assertEquals(4L, order.getRiderId());
        assertEquals(OrderStatus.READY_FOR_PICKUP, response.orderStatus());
    }

    @Test
    void forbidsAcceptingAnotherRidersRequest() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Rider otherRider = Rider.builder().id(5L).name("Sneha").online(true).build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .rider(otherRider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderRequestRepository.findById(10L)).thenReturn(Optional.of(pending));

        assertThrows(ForbiddenException.class, () -> riderService.acceptRequest(4L, 10L));
    }

    @Test
    void blocksAcceptingNonPendingRequest() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        RiderRequest rejected = RiderRequest.builder()
                .id(10L)
                .rider(rider)
                .status(RiderRequestStatus.REJECTED)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderRequestRepository.findById(10L)).thenReturn(Optional.of(rejected));

        assertThrows(ConflictException.class, () -> riderService.acceptRequest(4L, 10L));
    }

    @Test
    void blocksOfflineRiderFromAccepting() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(false).build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .rider(rider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderRequestRepository.findById(10L)).thenReturn(Optional.of(pending));

        assertThrows(ConflictException.class, () -> riderService.acceptRequest(4L, 10L));
    }

    @Test
    void blocksAcceptingWhenRiderAlreadyHasActiveOrder() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .rider(rider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderRequestRepository.findById(10L)).thenReturn(Optional.of(pending));
        when(orderRepository.existsByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(true);

        assertThrows(ConflictException.class, () -> riderService.acceptRequest(4L, 10L));
    }

    @Test
    void rejectsPendingRequestFlushesFirstAndOffersNextRider() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Rider nextRider = Rider.builder().id(5L).name("Sneha").online(true).build();
        Order order = Order.builder().id(100L).status(OrderStatus.ACCEPTED).build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .order(order)
                .rider(rider)
                .status(RiderRequestStatus.PENDING)
                .build();
        RiderRequest nextOffer = RiderRequest.builder()
                .id(11L)
                .order(order)
                .rider(nextRider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderRequestRepository.findById(10L)).thenReturn(Optional.of(pending));
        when(riderAssignmentService.assignRiderForOrder(order)).thenReturn(Optional.of(nextOffer));

        RiderRequestActionResponse response = riderService.rejectRequest(4L, 10L);

        assertEquals(RiderRequestStatus.REJECTED, response.requestStatus());
        assertEquals(5L, response.nextOfferedRiderId());

        InOrder inOrder = inOrder(riderRequestRepository, riderAssignmentService);
        inOrder.verify(riderRequestRepository).saveAndFlush(pending);
        inOrder.verify(riderAssignmentService).assignRiderForOrder(order);
    }

    @Test
    void rejectsPendingRequestWhenNoNextRiderAvailable() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Order order = Order.builder().id(100L).status(OrderStatus.ACCEPTED).build();
        RiderRequest pending = RiderRequest.builder()
                .id(10L)
                .order(order)
                .rider(rider)
                .status(RiderRequestStatus.PENDING)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderRequestRepository.findById(10L)).thenReturn(Optional.of(pending));
        when(riderAssignmentService.assignRiderForOrder(order)).thenReturn(Optional.empty());

        RiderRequestActionResponse response = riderService.rejectRequest(4L, 10L);

        assertEquals(RiderRequestStatus.REJECTED, response.requestStatus());
        assertNull(response.nextOfferedRiderId());
    }

    @Test
    void returnsActiveOrderDetailsForRider() {
        Customer customer = Customer.builder().id(1L).name("Aarav Sharma").phone("+919876543210").build();
        Restaurant restaurant = Restaurant.builder()
                .id(1L)
                .name("Spice Garden")
                .latitude(new BigDecimal("12.9716000"))
                .longitude(new BigDecimal("77.5946000"))
                .build();
        Order order = Order.builder()
                .id(100L)
                .riderId(4L)
                .customer(customer)
                .restaurant(restaurant)
                .status(OrderStatus.READY_FOR_PICKUP)
                .deliveryAddress("123 MG Road, Bengaluru")
                .deliveryLatitude(new BigDecimal("12.9756000"))
                .deliveryLongitude(new BigDecimal("77.6066000"))
                .totalAmount(new BigDecimal("780.00"))
                .build();

        when(riderRepository.existsById(4L)).thenReturn(true);
        when(orderRepository.findFirstByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(Optional.of(order));

        Optional<RiderActiveOrderResponse> result = riderService.getActiveOrder(4L);

        assertTrue(result.isPresent());
        RiderActiveOrderResponse active = result.get();
        assertEquals(100L, active.orderId());
        assertEquals(OrderStatus.READY_FOR_PICKUP, active.orderStatus());
        assertEquals("Spice Garden", active.restaurantName());
        assertEquals(new BigDecimal("12.9716000"), active.restaurantLatitude());
        assertEquals(new BigDecimal("77.5946000"), active.restaurantLongitude());
        assertEquals("123 MG Road, Bengaluru", active.deliveryAddress());
        assertEquals(new BigDecimal("12.9756000"), active.deliveryLatitude());
        assertEquals(new BigDecimal("77.6066000"), active.deliveryLongitude());
        assertEquals("Aarav Sharma", active.customerName());
        assertEquals("+919876543210", active.customerPhone());
        assertEquals(new BigDecimal("780.00"), active.totalAmount());
    }

    @Test
    void returnsEmptyWhenRiderHasNoActiveOrder() {
        when(riderRepository.existsById(4L)).thenReturn(true);
        when(orderRepository.findFirstByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(Optional.empty());

        assertTrue(riderService.getActiveOrder(4L).isEmpty());
    }

    @Test
    void throwsNotFoundWhenGettingActiveOrderForMissingRider() {
        when(riderRepository.existsById(999L)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () -> riderService.getActiveOrder(999L));
    }

    @Test
    void picksUpReadyOrderAssignedToRider() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Order order = Order.builder().id(100L).riderId(4L).status(OrderStatus.READY_FOR_PICKUP).build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(orderRepository.findById(100L)).thenReturn(Optional.of(order));

        RiderOrderResponse response = riderService.pickupOrder(4L, 100L);

        assertEquals(OrderStatus.PICKED_UP, response.status());
        assertEquals(4L, response.riderId());
        verify(stateMachine).validateTransition(OrderStatus.READY_FOR_PICKUP, OrderStatus.PICKED_UP);
        verify(orderRepository).saveAndFlush(order);
        verify(orderStatusHistoryRepository).save(any(OrderStatusHistory.class));
        verify(eventPublisher).publishEvent(new OrderStatusChangedEvent(100L));
    }

    @Test
    void forbidsPickingUpOrderAssignedToAnotherRider() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Order order = Order.builder().id(100L).riderId(5L).status(OrderStatus.READY_FOR_PICKUP).build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(orderRepository.findById(100L)).thenReturn(Optional.of(order));

        assertThrows(ForbiddenException.class, () -> riderService.pickupOrder(4L, 100L));
    }

    @Test
    void deliversOrderFlushesFirstAndRetriesWaitingOrders() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Order order = Order.builder().id(100L).riderId(4L).status(OrderStatus.PICKED_UP).build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(orderRepository.findById(100L)).thenReturn(Optional.of(order));

        RiderOrderResponse response = riderService.deliverOrder(4L, 100L);

        assertEquals(OrderStatus.DELIVERED, response.status());
        verify(stateMachine).validateTransition(OrderStatus.PICKED_UP, OrderStatus.DELIVERED);
        InOrder inOrder = inOrder(orderRepository, orderStatusHistoryRepository, riderAssignmentService);
        inOrder.verify(orderRepository).saveAndFlush(order);
        inOrder.verify(orderStatusHistoryRepository).save(any(OrderStatusHistory.class));
        inOrder.verify(riderAssignmentService).assignWaitingOrders();
        verify(eventPublisher).publishEvent(new OrderStatusChangedEvent(100L));
    }

    @Test
    void forbidsDeliveringOrderAssignedToAnotherRider() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        Order order = Order.builder().id(100L).riderId(5L).status(OrderStatus.PICKED_UP).build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(orderRepository.findById(100L)).thenReturn(Optional.of(order));

        assertThrows(ForbiddenException.class, () -> riderService.deliverOrder(4L, 100L));
    }

    @Test
    void rejectsInvalidCoordinatesOnLocationUpdate() {
        assertThrows(BadRequestException.class,
                () -> riderService.updateLocation(4L, null, new BigDecimal("77.59"), null));
        assertThrows(BadRequestException.class,
                () -> riderService.updateLocation(4L, new BigDecimal("91.0"), new BigDecimal("77.59"), null));
        assertThrows(BadRequestException.class,
                () -> riderService.updateLocation(4L, new BigDecimal("12.97"), new BigDecimal("-181.0"), null));
        verify(riderRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void throwsNotFoundWhenUpdatingLocationForMissingRider() {
        when(riderRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> riderService.updateLocation(999L, new BigDecimal("12.97"), new BigDecimal("77.59"), null));
    }

    @Test
    void createsLocationWhenNoneExistsYet() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        BigDecimal lat = new BigDecimal("12.9716000");
        BigDecimal lng = new BigDecimal("77.5946000");

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderLocationRepository.findById(4L)).thenReturn(Optional.empty());
        when(riderLocationRepository.saveAndFlush(any(RiderLocation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        RiderLocationResponse response = riderService.updateLocation(4L, lat, lng, null);

        assertEquals(4L, response.riderId());
        assertEquals(lat, response.latitude());
        assertEquals(lng, response.longitude());
        assertNotNull(response.updatedAt());
        assertTrue(response.updated());
        verify(riderLocationRepository).saveAndFlush(any(RiderLocation.class));
    }

    @Test
    void updatesExistingLocationAndRefreshesTimestampEvenWhenStationary() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        BigDecimal lat = new BigDecimal("12.9716000");
        BigDecimal lng = new BigDecimal("77.5946000");
        LocalDateTime oldTime = LocalDateTime.now().minusSeconds(20);
        RiderLocation existing = RiderLocation.builder()
                .riderId(4L)
                .latitude(lat)
                .longitude(lng)
                .updatedAt(oldTime)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderLocationRepository.findById(4L)).thenReturn(Optional.of(existing));
        when(riderLocationRepository.saveAndFlush(any(RiderLocation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        RiderLocationResponse response = riderService.updateLocation(4L, lat, lng, null);

        assertTrue(response.updated());
        assertTrue(response.updatedAt().isAfter(oldTime));
        verify(riderLocationRepository).saveAndFlush(existing);
        verify(eventPublisher).publishEvent(any(RiderLocationChangedEvent.class));
    }

    @Test
    void discardsOutOfOrderStaleLocationPing() {
        Rider rider = Rider.builder().id(4L).name("Arjun").online(true).build();
        LocalDateTime newerTime = LocalDateTime.now();
        LocalDateTime olderTime = newerTime.minusSeconds(15);
        RiderLocation existing = RiderLocation.builder()
                .riderId(4L)
                .latitude(new BigDecimal("12.9750000"))
                .longitude(new BigDecimal("77.6000000"))
                .updatedAt(newerTime)
                .build();

        when(riderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(rider));
        when(riderLocationRepository.findById(4L)).thenReturn(Optional.of(existing));

        RiderLocationResponse response = riderService.updateLocation(
                4L,
                new BigDecimal("12.9700000"),
                new BigDecimal("77.5900000"),
                olderTime
        );

        assertFalse(response.updated());
        assertEquals(new BigDecimal("12.9750000"), response.latitude());
        assertEquals(new BigDecimal("77.6000000"), response.longitude());
        assertEquals(newerTime, response.updatedAt());
        verify(riderLocationRepository, never()).saveAndFlush(any());
        verify(eventPublisher, never()).publishEvent(any());
    }
}
