package org.example.fooddeliverybackend.service;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.OrderActionResponse;
import org.example.fooddeliverybackend.dto.RestaurantOrderResponse;
import org.example.fooddeliverybackend.dto.TrackingDtos.OrderStatusChangedEvent;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.OrderStatusHistory;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.example.fooddeliverybackend.exception.ConflictException;
import org.example.fooddeliverybackend.exception.ForbiddenException;
import org.example.fooddeliverybackend.exception.ResourceNotFoundException;
import org.example.fooddeliverybackend.repository.OrderRepository;
import org.example.fooddeliverybackend.repository.OrderStatusHistoryRepository;
import org.example.fooddeliverybackend.repository.PaymentRepository;
import org.example.fooddeliverybackend.repository.RestaurantRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RestaurantOrderService {

    private final RestaurantRepository restaurantRepository;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderStateMachine stateMachine;
    private final RiderAssignmentService riderAssignmentService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public List<RestaurantOrderResponse> getPlacedOrders(Long restaurantId) {
        ensureRestaurantExists(restaurantId);

        return orderRepository
                .findByRestaurantIdAndStatusAndPaymentStatusOrderByPlacedAtAsc(
                        restaurantId, OrderStatus.PLACED, PaymentStatus.SUCCESS
                )
                .stream()
                .map(order -> RestaurantOrderResponse.builder()
                        .orderId(order.getId())
                        .status(order.getStatus())
                        .items(order.getItems().stream()
                                .map(i -> new RestaurantOrderResponse.ItemSummary(
                                        i.getMenuItem().getId(),
                                        i.getMenuItem().getName(),
                                        i.getQuantity(),
                                        i.getUnitPrice()))
                                .toList())
                        .build())
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderActionResponse acceptOrder(Long restaurantId, Long orderId) {
        Order order = getRestaurantOrder(restaurantId, orderId);

        if (order.getPaymentStatus() != PaymentStatus.SUCCESS) {
            throw new ConflictException("Order cannot be accepted without a successful payment");
        }
        stateMachine.validateTransition(order.getStatus(), OrderStatus.ACCEPTED);

        order.setStatus(OrderStatus.ACCEPTED);
        saveHistory(order, OrderStatus.ACCEPTED);
        riderAssignmentService.assignRiderForOrder(order);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(order.getId()));

        RiderAssignmentService.AssignmentInfo assignment = riderAssignmentService.getAssignmentInfo(order, true);
        return new OrderActionResponse(
                order.getId(),
                order.getStatus(),
                order.getPaymentStatus(),
                assignment.status(),
                assignment.message()
        );
    }

    @Transactional
    public OrderActionResponse rejectOrder(Long restaurantId, Long orderId) {
        Order order = getRestaurantOrder(restaurantId, orderId);
        stateMachine.validateTransition(order.getStatus(), OrderStatus.REJECTED);

        order.setStatus(OrderStatus.REJECTED);
        markRefundPendingIfPaid(order);
        saveHistory(order, OrderStatus.REJECTED);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(order.getId()));

        return new OrderActionResponse(order.getId(), order.getStatus(), order.getPaymentStatus());
    }

    @Transactional
    public OrderActionResponse markOrderReady(Long restaurantId, Long orderId) {
        Order order = getRestaurantOrder(restaurantId, orderId);
        stateMachine.validateTransition(order.getStatus(), OrderStatus.READY_FOR_PICKUP);

        order.setStatus(OrderStatus.READY_FOR_PICKUP);
        saveHistory(order, OrderStatus.READY_FOR_PICKUP);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(order.getId()));

        RiderAssignmentService.AssignmentInfo assignment = riderAssignmentService.getAssignmentInfo(order, true);
        return new OrderActionResponse(
                order.getId(),
                order.getStatus(),
                order.getPaymentStatus(),
                assignment.status(),
                assignment.message()
        );
    }

    private void ensureRestaurantExists(Long restaurantId) {
        if (!restaurantRepository.existsById(restaurantId)) {
            throw new ResourceNotFoundException("Restaurant not found: " + restaurantId);
        }
    }

    private Order getRestaurantOrder(Long restaurantId, Long orderId) {
        ensureRestaurantExists(restaurantId);
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (!order.getRestaurant().getId().equals(restaurantId)) {
            throw new ForbiddenException("Order does not belong to restaurant " + restaurantId);
        }
        return order;
    }

    private void markRefundPendingIfPaid(Order order) {
        if (order.getPaymentStatus() == PaymentStatus.SUCCESS) {
            order.setPaymentStatus(PaymentStatus.REFUND_PENDING);
            paymentRepository.findFirstByOrderIdAndStatusOrderByIdDesc(order.getId(), PaymentStatus.SUCCESS)
                    .ifPresent(p -> p.setStatus(PaymentStatus.REFUND_PENDING));
        }
    }

    private void saveHistory(Order order, OrderStatus status) {
        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .order(order)
                .status(status)
                .build());
    }
}
