package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.dto.TrackingDtos.LocationUpdateEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.RiderLocationChangedEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.StatusUpdateEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingEndedEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingSnapshotResponse;
import org.example.fooddeliverybackend.entity.Customer;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.example.fooddeliverybackend.entity.Restaurant;
import org.example.fooddeliverybackend.entity.Rider;
import org.example.fooddeliverybackend.entity.RiderLocation;
import org.example.fooddeliverybackend.exception.ForbiddenException;
import org.example.fooddeliverybackend.exception.ResourceNotFoundException;
import org.example.fooddeliverybackend.repository.CustomerRepository;
import org.example.fooddeliverybackend.repository.OrderRepository;
import org.example.fooddeliverybackend.repository.RiderLocationRepository;
import org.example.fooddeliverybackend.repository.RiderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderTrackingServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private RiderRepository riderRepository;

    @Mock
    private RiderLocationRepository riderLocationRepository;

    @Mock
    private EtaCalculator etaCalculator;

    @Mock
    private OrderTrackingHub orderTrackingHub;

    @InjectMocks
    private OrderTrackingService orderTrackingService;

    private Order sampleOrder(Long orderId, Long customerId, Long riderId, OrderStatus status) {
        return Order.builder()
                .id(orderId)
                .customer(Customer.builder().id(customerId).name("Aarav").build())
                .restaurant(Restaurant.builder()
                        .id(1L)
                        .name("Spice Garden")
                        .latitude(new BigDecimal("12.9715987"))
                        .longitude(new BigDecimal("77.5945627"))
                        .build())
                .riderId(riderId)
                .status(status)
                .paymentStatus(PaymentStatus.SUCCESS)
                .deliveryAddress("123 MG Road")
                .deliveryLatitude(new BigDecimal("12.9756000"))
                .deliveryLongitude(new BigDecimal("77.6066000"))
                .build();
    }

    @Test
    void forbidsAnotherCustomerFromViewingTracking() {
        Order order = sampleOrder(1L, 1L, 4L, OrderStatus.PICKED_UP);
        when(customerRepository.existsById(2L)).thenReturn(true);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        assertThrows(ForbiddenException.class, () -> orderTrackingService.getTrackingSnapshot(2L, 1L));
        verify(orderTrackingHub, never()).subscribe(any(), any());
    }

    @Test
    void throwsNotFoundForMissingCustomerOrOrder() {
        when(customerRepository.existsById(99L)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () -> orderTrackingService.getTrackingSnapshot(99L, 1L));

        when(customerRepository.existsById(1L)).thenReturn(true);
        when(orderRepository.findById(999L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> orderTrackingService.getTrackingSnapshot(1L, 999L));
    }

    @Test
    void buildsFullSnapshotWithRiderLocationAndEta() {
        Order order = sampleOrder(1L, 1L, 4L, OrderStatus.PICKED_UP);
        LocalDateTime locTime = LocalDateTime.now();
        RiderLocation location = RiderLocation.builder()
                .riderId(4L)
                .latitude(new BigDecimal("12.9730000"))
                .longitude(new BigDecimal("77.5990000"))
                .updatedAt(locTime)
                .build();

        when(customerRepository.existsById(1L)).thenReturn(true);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
        when(riderRepository.findById(4L)).thenReturn(Optional.of(Rider.builder().id(4L).name("Arjun").build()));
        when(riderLocationRepository.findById(4L)).thenReturn(Optional.of(location));
        when(etaCalculator.calculateEtaMinutes(
                OrderStatus.PICKED_UP,
                location.getLatitude(),
                location.getLongitude(),
                order.getRestaurant().getLatitude(),
                order.getRestaurant().getLongitude(),
                order.getDeliveryLatitude(),
                order.getDeliveryLongitude()
        )).thenReturn(4);

        TrackingSnapshotResponse snapshot = orderTrackingService.getTrackingSnapshot(1L, 1L);

        assertEquals(1L, snapshot.orderId());
        assertEquals(OrderStatus.PICKED_UP, snapshot.status());
        assertFalse(snapshot.terminal());
        assertEquals("Spice Garden", snapshot.restaurant().name());
        assertNotNull(snapshot.rider());
        assertEquals("Arjun", snapshot.rider().name());
        assertEquals(locTime, snapshot.rider().locationUpdatedAt());
        assertEquals(4, snapshot.etaMinutes());
    }

    @Test
    void pushesLocationEventOnlyWhenRiderHasActiveOrder() {
        Order activeOrder = sampleOrder(1L, 1L, 4L, OrderStatus.PICKED_UP);
        LocalDateTime now = LocalDateTime.now();
        RiderLocationChangedEvent event = new RiderLocationChangedEvent(
                4L, new BigDecimal("12.9740000"), new BigDecimal("77.6000000"), now
        );

        when(orderRepository.findFirstByRiderIdAndStatusIn(4L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(Optional.of(activeOrder));
        when(etaCalculator.calculateEtaMinutes(any(), any(), any(), any(), any(), any(), any())).thenReturn(3);

        orderTrackingService.handleRiderLocationChanged(event);

        ArgumentCaptor<LocationUpdateEvent> captor = ArgumentCaptor.forClass(LocationUpdateEvent.class);
        verify(orderTrackingHub).sendLocation(eq(1L), captor.capture());
        assertEquals(3, captor.getValue().etaMinutes());
        assertEquals(4L, captor.getValue().riderId());

        when(orderRepository.findFirstByRiderIdAndStatusIn(5L, RiderAssignmentService.ACTIVE_ORDER_STATUSES))
                .thenReturn(Optional.empty());
        orderTrackingService.handleRiderLocationChanged(new RiderLocationChangedEvent(
                5L, new BigDecimal("12.9740000"), new BigDecimal("77.6000000"), now
        ));
        verify(orderTrackingHub, never()).sendLocation(eq(2L), any());
    }

    @Test
    void completesStreamOnlyWhenStatusBecomesTerminal() {
        Order pickedUp = sampleOrder(1L, 1L, 4L, OrderStatus.PICKED_UP);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(pickedUp));
        when(riderLocationRepository.findById(4L)).thenReturn(Optional.empty());
        when(etaCalculator.calculateEtaMinutes(any(), any(), any(), any(), any(), any(), any())).thenReturn(null);

        orderTrackingService.handleOrderStatusChanged(1L);
        verify(orderTrackingHub).sendStatus(eq(1L), any(StatusUpdateEvent.class));
        verify(orderTrackingHub, never()).completeOrder(eq(1L), any());

        Order delivered = sampleOrder(1L, 1L, 4L, OrderStatus.DELIVERED);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(delivered));
        when(etaCalculator.calculateEtaMinutes(any(), any(), any(), any(), any(), any(), any())).thenReturn(0);

        orderTrackingService.handleOrderStatusChanged(1L);
        ArgumentCaptor<TrackingEndedEvent> endedCaptor = ArgumentCaptor.forClass(TrackingEndedEvent.class);
        verify(orderTrackingHub).completeOrder(eq(1L), endedCaptor.capture());
        assertEquals(OrderStatus.DELIVERED, endedCaptor.getValue().status());
        assertEquals(0, endedCaptor.getValue().etaMinutes());
        assertTrue(endedCaptor.getValue().message().toLowerCase().contains("delivered"));
    }
}
