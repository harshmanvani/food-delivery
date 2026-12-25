package org.example.fooddeliverybackend.service;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.OrderItemRequest;
import org.example.fooddeliverybackend.dto.PlaceOrderRequest;
import org.example.fooddeliverybackend.dto.PlaceOrderResponse;
import org.example.fooddeliverybackend.entity.Customer;
import org.example.fooddeliverybackend.entity.MenuItem;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderItem;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.OrderStatusHistory;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.example.fooddeliverybackend.entity.Restaurant;
import org.example.fooddeliverybackend.exception.BadRequestException;
import org.example.fooddeliverybackend.exception.ConflictException;
import org.example.fooddeliverybackend.exception.ForbiddenException;
import org.example.fooddeliverybackend.exception.ResourceNotFoundException;
import org.example.fooddeliverybackend.repository.CustomerRepository;
import org.example.fooddeliverybackend.repository.MenuItemRepository;
import org.example.fooddeliverybackend.repository.OrderRepository;
import org.example.fooddeliverybackend.repository.OrderStatusHistoryRepository;
import org.example.fooddeliverybackend.repository.RestaurantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final BigDecimal MIN_LAT = new BigDecimal("-90");
    private static final BigDecimal MAX_LAT = new BigDecimal("90");
    private static final BigDecimal MIN_LNG = new BigDecimal("-180");
    private static final BigDecimal MAX_LNG = new BigDecimal("180");

    public record CustomerOrderResponse(
            Long orderId,
            OrderStatus status,
            PaymentStatus paymentStatus,
            Long riderId,
            RiderAssignmentService.AssignmentStatus riderAssignmentStatus,
            String message
    ) {}

    private final CustomerRepository customerRepository;
    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderPricingCalculator pricingCalculator;
    private final RiderAssignmentService riderAssignmentService;

    @Transactional(readOnly = true)
    public CustomerOrderResponse getOrderStatus(Long customerId, Long orderId) {
        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException("Customer not found: " + customerId);
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (!order.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("Order does not belong to customer " + customerId);
        }

        RiderAssignmentService.AssignmentInfo assignment = riderAssignmentService.getAssignmentInfo(order, false);
        return new CustomerOrderResponse(
                order.getId(),
                order.getStatus(),
                order.getPaymentStatus(),
                order.getRiderId(),
                assignment.status(),
                assignment.message()
        );
    }

    @Transactional
    public PlaceOrderResponse placeOrder(Long customerId, PlaceOrderRequest request) {
        validateRequest(request);

        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found: " + customerId));

        Restaurant restaurant = restaurantRepository.findById(request.getRestaurantId())
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found: " + request.getRestaurantId()));

        List<Long> menuItemIds = request.getItems().stream()
                .map(OrderItemRequest::getMenuItemId)
                .toList();

        Map<Long, MenuItem> menuItemsById = menuItemRepository.findAllById(menuItemIds).stream()
                .collect(Collectors.toMap(MenuItem::getId, Function.identity()));

        List<OrderItem> orderItems = new ArrayList<>();
        for (OrderItemRequest itemRequest : request.getItems()) {
            MenuItem menuItem = menuItemsById.get(itemRequest.getMenuItemId());
            if (menuItem == null) {
                throw new ResourceNotFoundException("Menu item not found: " + itemRequest.getMenuItemId());
            }
            if (!menuItem.getRestaurant().getId().equals(restaurant.getId())) {
                throw new ConflictException(
                        "Menu item '" + menuItem.getName() + "' does not belong to restaurant '" + restaurant.getName() + "'"
                );
            }
            if (!menuItem.isAvailable()) {
                throw new ConflictException("Menu item '" + menuItem.getName() + "' is currently unavailable");
            }

            // Always use the price from the database, never anything from the request
            orderItems.add(OrderItem.builder()
                    .restaurantId(restaurant.getId())
                    .menuItem(menuItem)
                    .quantity(itemRequest.getQuantity())
                    .unitPrice(menuItem.getPrice())
                    .build());
        }

        OrderPricingCalculator.PriceBreakdown pricing = pricingCalculator.calculate(orderItems);

        Order order = Order.builder()
                .customer(customer)
                .restaurant(restaurant)
                .status(OrderStatus.PAYMENT_PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .deliveryFee(pricing.deliveryFee())
                .platformFee(pricing.platformFee())
                .taxAmount(pricing.taxAmount())
                .totalAmount(pricing.totalAmount())
                .deliveryAddress(request.getDeliveryAddress().trim())
                .deliveryLatitude(request.getDeliveryLatitude())
                .deliveryLongitude(request.getDeliveryLongitude())
                .placedAt(null)
                .build();

        for (OrderItem item : orderItems) {
            order.addItem(item);
        }

        Order savedOrder = orderRepository.save(order);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .order(savedOrder)
                .status(OrderStatus.PAYMENT_PENDING)
                .build());

        return PlaceOrderResponse.builder()
                .orderId(savedOrder.getId())
                .status(savedOrder.getStatus())
                .totalAmount(savedOrder.getTotalAmount())
                .build();
    }

    private void validateRequest(PlaceOrderRequest request) {
        if (request == null) {
            throw new BadRequestException("Request body is required");
        }
        if (request.getRestaurantId() == null) {
            throw new BadRequestException("restaurantId is required");
        }
        if (request.getDeliveryAddress() == null || request.getDeliveryAddress().isBlank()) {
            throw new BadRequestException("deliveryAddress is required");
        }
        if (request.getDeliveryLatitude() == null
                || request.getDeliveryLatitude().compareTo(MIN_LAT) < 0
                || request.getDeliveryLatitude().compareTo(MAX_LAT) > 0) {
            throw new BadRequestException("deliveryLatitude must be between -90 and 90");
        }
        if (request.getDeliveryLongitude() == null
                || request.getDeliveryLongitude().compareTo(MIN_LNG) < 0
                || request.getDeliveryLongitude().compareTo(MAX_LNG) > 0) {
            throw new BadRequestException("deliveryLongitude must be between -180 and 180");
        }
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new BadRequestException("items must contain at least one item");
        }

        Set<Long> seenItemIds = new HashSet<>();
        for (OrderItemRequest item : request.getItems()) {
            if (item == null || item.getMenuItemId() == null) {
                throw new BadRequestException("menuItemId is required for every item");
            }
            if (item.getQuantity() == null || item.getQuantity() <= 0) {
                throw new BadRequestException("quantity must be greater than 0");
            }
            if (!seenItemIds.add(item.getMenuItemId())) {
                throw new BadRequestException("Duplicate menuItemId in order: " + item.getMenuItemId());
            }
        }
    }
}
