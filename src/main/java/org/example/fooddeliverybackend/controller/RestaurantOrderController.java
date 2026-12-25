package org.example.fooddeliverybackend.controller;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.OrderActionResponse;
import org.example.fooddeliverybackend.dto.RestaurantOrderResponse;
import org.example.fooddeliverybackend.service.RestaurantOrderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/restaurants/{restaurantId}/orders")
@RequiredArgsConstructor
public class RestaurantOrderController {

    private final RestaurantOrderService restaurantOrderService;

    @GetMapping
    public List<RestaurantOrderResponse> getPlacedOrders(@PathVariable Long restaurantId) {
        return restaurantOrderService.getPlacedOrders(restaurantId);
    }

    @PutMapping("/{orderId}/accept")
    public OrderActionResponse acceptOrder(@PathVariable Long restaurantId, @PathVariable Long orderId) {
        return restaurantOrderService.acceptOrder(restaurantId, orderId);
    }

    @PutMapping("/{orderId}/reject")
    public OrderActionResponse rejectOrder(@PathVariable Long restaurantId, @PathVariable Long orderId) {
        return restaurantOrderService.rejectOrder(restaurantId, orderId);
    }

    @PutMapping("/{orderId}/ready")
    public OrderActionResponse markOrderReady(@PathVariable Long restaurantId, @PathVariable Long orderId) {
        return restaurantOrderService.markOrderReady(restaurantId, orderId);
    }
}
