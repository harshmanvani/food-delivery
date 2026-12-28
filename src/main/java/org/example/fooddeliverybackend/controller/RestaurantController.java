package org.example.fooddeliverybackend.controller;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.MenuItemResponse;
import org.example.fooddeliverybackend.dto.RestaurantResponse;
import org.example.fooddeliverybackend.service.RestaurantCatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/restaurants")
@RequiredArgsConstructor
public class RestaurantController {

    private final RestaurantCatalogService restaurantCatalogService;

    @GetMapping
    public List<RestaurantResponse> getRestaurants() {
        return restaurantCatalogService.getRestaurants();
    }

    @GetMapping("/{restaurantId}/menu")
    public List<MenuItemResponse> getMenu(@PathVariable Long restaurantId) {
        return restaurantCatalogService.getMenu(restaurantId);
    }
}
