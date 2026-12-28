package org.example.fooddeliverybackend.service;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.MenuItemResponse;
import org.example.fooddeliverybackend.dto.RestaurantResponse;
import org.example.fooddeliverybackend.exception.ResourceNotFoundException;
import org.example.fooddeliverybackend.repository.MenuItemRepository;
import org.example.fooddeliverybackend.repository.RestaurantRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RestaurantCatalogService {

    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;

    @Transactional(readOnly = true)
    public List<RestaurantResponse> getRestaurants() {
        return restaurantRepository.findAll(Sort.by(Sort.Direction.ASC, "id"))
                .stream()
                .map(r -> new RestaurantResponse(
                        r.getId(),
                        r.getName(),
                        r.getLatitude(),
                        r.getLongitude()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MenuItemResponse> getMenu(Long restaurantId) {
        if (!restaurantRepository.existsById(restaurantId)) {
            throw new ResourceNotFoundException("Restaurant not found: " + restaurantId);
        }

        return menuItemRepository.findByRestaurantIdOrderByIdAsc(restaurantId)
                .stream()
                .map(item -> new MenuItemResponse(
                        item.getId(),
                        restaurantId,
                        item.getName(),
                        item.getPrice(),
                        item.isAvailable()
                ))
                .toList();
    }
}
