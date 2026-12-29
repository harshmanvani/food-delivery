package org.example.fooddeliverybackend.service;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.TrackingDtos.OrderStatusChangedEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.RiderLocationChangedEvent;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.OrderStatusHistory;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class RiderService {

    private static final BigDecimal MIN_LAT = new BigDecimal("-90");
    private static final BigDecimal MAX_LAT = new BigDecimal("90");
    private static final BigDecimal MIN_LNG = new BigDecimal("-180");
    private static final BigDecimal MAX_LNG = new BigDecimal("180");

    public record RiderStatusResponse(Long riderId, String name, boolean online) {}

    public record RiderLocationResponse(
            Long riderId,
            BigDecimal latitude,
            BigDecimal longitude,
            LocalDateTime updatedAt,
            boolean updated
    ) {}

    public record RiderRequestResponse(
            Long requestId,
            Long orderId,
            String restaurantName,
            String deliveryAddress,
            BigDecimal totalAmount,
            RiderRequestStatus status,
            LocalDateTime requestedAt
    ) {}

    public record RiderRequestActionResponse(
            Long requestId,
            Long orderId,
            Long riderId,
            RiderRequestStatus requestStatus,
            OrderStatus orderStatus,
            Long nextOfferedRiderId
    ) {}

    public record RiderActiveOrderResponse(
            Long orderId,
            OrderStatus orderStatus,
            String restaurantName,
            BigDecimal restaurantLatitude,
            BigDecimal restaurantLongitude,
            String deliveryAddress,
            BigDecimal deliveryLatitude,
            BigDecimal deliveryLongitude,
            String customerName,
            String customerPhone,
            BigDecimal totalAmount
    ) {}

    public record RiderOrderResponse(Long orderId, Long riderId, OrderStatus status) {}

    private final RiderRepository riderRepository;
    private final RiderLocationRepository riderLocationRepository;
    private final RiderRequestRepository riderRequestRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderStateMachine stateMachine;
    private final RiderAssignmentService riderAssignmentService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public RiderStatusResponse updateStatus(Long riderId, Boolean online) {
        if (online == null) {
            throw new BadRequestException("online is required");
        }

        Rider rider = lockRiderOrThrow(riderId);

        if (!online) {
            if (orderRepository.existsByRiderIdAndStatusIn(riderId, RiderAssignmentService.ACTIVE_ORDER_STATUSES)) {
                throw new ConflictException("Rider cannot go offline while having an active order");
            }

            rider.setOnline(false);
            riderRepository.saveAndFlush(rider);

            riderRequestRepository.findByRiderIdAndStatus(riderId, RiderRequestStatus.PENDING)
                    .ifPresent(pending -> {
                        pending.setStatus(RiderRequestStatus.EXPIRED);
                        riderRequestRepository.saveAndFlush(pending);
                        riderAssignmentService.assignRiderForOrder(pending.getOrder());
                    });
        } else {
            rider.setOnline(true);
            riderRepository.saveAndFlush(rider);
            riderAssignmentService.assignWaitingOrders();
        }

        return new RiderStatusResponse(rider.getId(), rider.getName(), rider.isOnline());
    }

    @Transactional
    public RiderLocationResponse updateLocation(
            Long riderId,
            BigDecimal latitude,
            BigDecimal longitude,
            LocalDateTime recordedAt
    ) {
        validateCoordinates(latitude, longitude);
        lockRiderOrThrow(riderId);

        RiderLocation location = riderLocationRepository.findById(riderId).orElse(null);

        // Discard out-of-order pings older than the latest stored timestamp
        if (location != null
                && recordedAt != null
                && location.getUpdatedAt() != null
                && recordedAt.isBefore(location.getUpdatedAt())) {
            return new RiderLocationResponse(
                    location.getRiderId(),
                    location.getLatitude(),
                    location.getLongitude(),
                    location.getUpdatedAt(),
                    false
            );
        }

        // Always store server timestamp so "last seen" stays accurate even when stationary
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
        if (location == null) {
            location = RiderLocation.builder()
                    .riderId(riderId)
                    .latitude(latitude)
                    .longitude(longitude)
                    .updatedAt(now)
                    .build();
        } else {
            location.setLatitude(latitude);
            location.setLongitude(longitude);
            location.setUpdatedAt(now);
        }

        RiderLocation saved = riderLocationRepository.saveAndFlush(location);
        eventPublisher.publishEvent(new RiderLocationChangedEvent(
                saved.getRiderId(),
                saved.getLatitude(),
                saved.getLongitude(),
                saved.getUpdatedAt()
        ));
        return new RiderLocationResponse(
                saved.getRiderId(),
                saved.getLatitude(),
                saved.getLongitude(),
                saved.getUpdatedAt(),
                true
        );
    }

    @Transactional(readOnly = true)
    public List<RiderRequestResponse> getPendingRequests(Long riderId) {
        if (!riderRepository.existsById(riderId)) {
            throw new ResourceNotFoundException("Rider not found: " + riderId);
        }

        return riderRequestRepository.findByRiderIdAndStatus(riderId, RiderRequestStatus.PENDING)
                .map(req -> {
                    Order order = req.getOrder();
                    return List.of(new RiderRequestResponse(
                            req.getId(),
                            order.getId(),
                            order.getRestaurant().getName(),
                            order.getDeliveryAddress(),
                            order.getTotalAmount(),
                            req.getStatus(),
                            req.getRequestedAt()
                    ));
                })
                .orElseGet(List::of);
    }

    @Transactional(readOnly = true)
    public Optional<RiderActiveOrderResponse> getActiveOrder(Long riderId) {
        if (!riderRepository.existsById(riderId)) {
            throw new ResourceNotFoundException("Rider not found: " + riderId);
        }

        return orderRepository.findFirstByRiderIdAndStatusIn(riderId, RiderAssignmentService.ACTIVE_ORDER_STATUSES)
                .map(order -> new RiderActiveOrderResponse(
                        order.getId(),
                        order.getStatus(),
                        order.getRestaurant().getName(),
                        order.getRestaurant().getLatitude(),
                        order.getRestaurant().getLongitude(),
                        order.getDeliveryAddress(),
                        order.getDeliveryLatitude(),
                        order.getDeliveryLongitude(),
                        order.getCustomer().getName(),
                        order.getCustomer().getPhone(),
                        order.getTotalAmount()
                ));
    }

    @Transactional
    public RiderRequestActionResponse acceptRequest(Long riderId, Long requestId) {
        Rider rider = lockRiderOrThrow(riderId);
        RiderRequest request = getOwnedPendingRequest(riderId, requestId);

        if (!rider.isOnline()) {
            throw new ConflictException("Offline rider cannot accept an order");
        }
        if (orderRepository.existsByRiderIdAndStatusIn(riderId, RiderAssignmentService.ACTIVE_ORDER_STATUSES)) {
            throw new ConflictException("Rider already has an active order");
        }

        Long orderId = request.getOrder().getId();
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (order.getRiderId() != null) {
            throw new ConflictException("Order is already assigned to another rider");
        }
        if (order.getStatus() != OrderStatus.ACCEPTED && order.getStatus() != OrderStatus.READY_FOR_PICKUP) {
            throw new ConflictException("Order cannot be accepted in status: " + order.getStatus());
        }

        request.setStatus(RiderRequestStatus.ACCEPTED);
        order.setRiderId(riderId);

        riderRequestRepository.saveAndFlush(request);
        orderRepository.saveAndFlush(order);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(order.getId()));

        return new RiderRequestActionResponse(
                request.getId(),
                order.getId(),
                riderId,
                request.getStatus(),
                order.getStatus(),
                null
        );
    }

    @Transactional
    public RiderRequestActionResponse rejectRequest(Long riderId, Long requestId) {
        lockRiderOrThrow(riderId);
        RiderRequest request = getOwnedPendingRequest(riderId, requestId);

        Order order = request.getOrder();
        request.setStatus(RiderRequestStatus.REJECTED);
        riderRequestRepository.saveAndFlush(request);

        Optional<RiderRequest> nextOffer = riderAssignmentService.assignRiderForOrder(order);
        Long nextRiderId = nextOffer.map(r -> r.getRider().getId()).orElse(null);

        return new RiderRequestActionResponse(
                request.getId(),
                order.getId(),
                riderId,
                request.getStatus(),
                order.getStatus(),
                nextRiderId
        );
    }

    @Transactional
    public RiderOrderResponse pickupOrder(Long riderId, Long orderId) {
        lockRiderOrThrow(riderId);
        Order order = getOwnedOrder(riderId, orderId);

        stateMachine.validateTransition(order.getStatus(), OrderStatus.PICKED_UP);
        order.setStatus(OrderStatus.PICKED_UP);
        orderRepository.saveAndFlush(order);
        saveHistory(order, OrderStatus.PICKED_UP);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(order.getId()));

        return new RiderOrderResponse(order.getId(), riderId, order.getStatus());
    }

    @Transactional
    public RiderOrderResponse deliverOrder(Long riderId, Long orderId) {
        lockRiderOrThrow(riderId);
        Order order = getOwnedOrder(riderId, orderId);

        stateMachine.validateTransition(order.getStatus(), OrderStatus.DELIVERED);
        order.setStatus(OrderStatus.DELIVERED);
        orderRepository.saveAndFlush(order);
        saveHistory(order, OrderStatus.DELIVERED);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(order.getId()));

        // Flush above frees active_rider_id in DB so this rider can immediately take a waiting order
        riderAssignmentService.assignWaitingOrders();

        return new RiderOrderResponse(order.getId(), riderId, order.getStatus());
    }

    private Rider lockRiderOrThrow(Long riderId) {
        return riderRepository.findByIdForUpdate(riderId)
                .orElseThrow(() -> new ResourceNotFoundException("Rider not found: " + riderId));
    }

    private RiderRequest getOwnedPendingRequest(Long riderId, Long requestId) {
        RiderRequest request = riderRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Rider request not found: " + requestId));

        if (!request.getRider().getId().equals(riderId)) {
            throw new ForbiddenException("Rider request does not belong to rider " + riderId);
        }
        if (request.getStatus() != RiderRequestStatus.PENDING) {
            throw new ConflictException("Rider request is already " + request.getStatus());
        }
        return request;
    }

    private Order getOwnedOrder(Long riderId, Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (!riderId.equals(order.getRiderId())) {
            throw new ForbiddenException("Order is not assigned to rider " + riderId);
        }
        return order;
    }

    private void validateCoordinates(BigDecimal latitude, BigDecimal longitude) {
        if (latitude == null || latitude.compareTo(MIN_LAT) < 0 || latitude.compareTo(MAX_LAT) > 0) {
            throw new BadRequestException("latitude must be between -90 and 90");
        }
        if (longitude == null || longitude.compareTo(MIN_LNG) < 0 || longitude.compareTo(MAX_LNG) > 0) {
            throw new BadRequestException("longitude must be between -180 and 180");
        }
    }

    private void saveHistory(Order order, OrderStatus status) {
        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .order(order)
                .status(status)
                .build());
    }
}
