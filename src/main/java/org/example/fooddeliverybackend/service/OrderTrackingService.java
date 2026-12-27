package org.example.fooddeliverybackend.service;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.TrackingDtos.DeliveryInfo;
import org.example.fooddeliverybackend.dto.TrackingDtos.LocationUpdateEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.RestaurantInfo;
import org.example.fooddeliverybackend.dto.TrackingDtos.RiderInfo;
import org.example.fooddeliverybackend.dto.TrackingDtos.RiderLocationChangedEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.StatusUpdateEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingEndedEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingSnapshotResponse;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.Restaurant;
import org.example.fooddeliverybackend.entity.Rider;
import org.example.fooddeliverybackend.entity.RiderLocation;
import org.example.fooddeliverybackend.exception.ForbiddenException;
import org.example.fooddeliverybackend.exception.ResourceNotFoundException;
import org.example.fooddeliverybackend.repository.CustomerRepository;
import org.example.fooddeliverybackend.repository.OrderRepository;
import org.example.fooddeliverybackend.repository.RiderLocationRepository;
import org.example.fooddeliverybackend.repository.RiderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class OrderTrackingService {

    public static final Set<OrderStatus> TERMINAL_STATUSES = EnumSet.of(
            OrderStatus.DELIVERED,
            OrderStatus.REJECTED,
            OrderStatus.CANCELLED,
            OrderStatus.FAILED
    );

    private final CustomerRepository customerRepository;
    private final OrderRepository orderRepository;
    private final RiderRepository riderRepository;
    private final RiderLocationRepository riderLocationRepository;
    private final EtaCalculator etaCalculator;
    private final OrderTrackingHub orderTrackingHub;

    @Transactional(readOnly = true)
    public TrackingSnapshotResponse getTrackingSnapshot(Long customerId, Long orderId) {
        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException("Customer not found: " + customerId);
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (!order.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("Order does not belong to customer " + customerId);
        }

        return buildSnapshot(order);
    }

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public void handleRiderLocationChanged(RiderLocationChangedEvent event) {
        Optional<Order> activeOrderOpt = orderRepository.findFirstByRiderIdAndStatusIn(
                event.riderId(),
                RiderAssignmentService.ACTIVE_ORDER_STATUSES
        );
        if (activeOrderOpt.isEmpty()) {
            return;
        }

        Order order = activeOrderOpt.get();
        if (TERMINAL_STATUSES.contains(order.getStatus())) {
            return;
        }

        Restaurant restaurant = order.getRestaurant();
        Integer etaMinutes = etaCalculator.calculateEtaMinutes(
                order.getStatus(),
                event.latitude(),
                event.longitude(),
                restaurant.getLatitude(),
                restaurant.getLongitude(),
                order.getDeliveryLatitude(),
                order.getDeliveryLongitude()
        );

        orderTrackingHub.sendLocation(order.getId(), new LocationUpdateEvent(
                order.getId(),
                event.riderId(),
                event.latitude(),
                event.longitude(),
                event.updatedAt(),
                etaMinutes
        ));
    }

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public void handleOrderStatusChanged(Long orderId) {
        Optional<Order> orderOpt = orderRepository.findById(orderId);
        if (orderOpt.isEmpty()) {
            return;
        }

        Order order = orderOpt.get();
        RiderLocation location = order.getRiderId() == null
                ? null
                : riderLocationRepository.findById(order.getRiderId()).orElse(null);

        Integer etaMinutes = calculateEta(order, location);
        LocalDateTime eventTime = order.getUpdatedAt() != null
                ? order.getUpdatedAt()
                : LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);

        orderTrackingHub.sendStatus(order.getId(), new StatusUpdateEvent(
                order.getId(),
                order.getStatus(),
                order.getPaymentStatus(),
                order.getRiderId(),
                etaMinutes,
                eventTime
        ));

        if (TERMINAL_STATUSES.contains(order.getStatus())) {
            orderTrackingHub.completeOrder(order.getId(), new TrackingEndedEvent(
                    order.getId(),
                    order.getStatus(),
                    etaMinutes,
                    OrderTrackingHub.endedMessage(order.getStatus())
            ));
        }
    }

    private TrackingSnapshotResponse buildSnapshot(Order order) {
        Restaurant restaurant = order.getRestaurant();
        Long riderId = order.getRiderId();

        RiderInfo riderInfo = null;
        RiderLocation location = null;
        if (riderId != null) {
            String riderName = riderRepository.findById(riderId)
                    .map(Rider::getName)
                    .orElse(null);
            location = riderLocationRepository.findById(riderId).orElse(null);
            riderInfo = new RiderInfo(
                    riderId,
                    riderName,
                    location == null ? null : location.getLatitude(),
                    location == null ? null : location.getLongitude(),
                    location == null ? null : location.getUpdatedAt()
            );
        }

        Integer etaMinutes = calculateEta(order, location);
        boolean terminal = TERMINAL_STATUSES.contains(order.getStatus());

        return new TrackingSnapshotResponse(
                order.getId(),
                order.getStatus(),
                order.getPaymentStatus(),
                terminal,
                new RestaurantInfo(
                        restaurant.getId(),
                        restaurant.getName(),
                        restaurant.getLatitude(),
                        restaurant.getLongitude()
                ),
                new DeliveryInfo(
                        order.getDeliveryAddress(),
                        order.getDeliveryLatitude(),
                        order.getDeliveryLongitude()
                ),
                riderInfo,
                etaMinutes,
                order.getUpdatedAt()
        );
    }

    private Integer calculateEta(Order order, RiderLocation location) {
        BigDecimal riderLat = location == null ? null : location.getLatitude();
        BigDecimal riderLng = location == null ? null : location.getLongitude();
        Restaurant restaurant = order.getRestaurant();

        return etaCalculator.calculateEtaMinutes(
                order.getStatus(),
                riderLat,
                riderLng,
                restaurant.getLatitude(),
                restaurant.getLongitude(),
                order.getDeliveryLatitude(),
                order.getDeliveryLongitude()
        );
    }
}
