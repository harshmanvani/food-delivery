package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.exception.InvalidOrderTransitionException;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

@Component
public class OrderStateMachine {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS;

    static {
        Map<OrderStatus, Set<OrderStatus>> transitions = new EnumMap<>(OrderStatus.class);

        transitions.put(
                OrderStatus.PAYMENT_PENDING,
                EnumSet.of(OrderStatus.PLACED, OrderStatus.FAILED, OrderStatus.CANCELLED)
        );
        transitions.put(
                OrderStatus.PLACED,
                EnumSet.of(OrderStatus.ACCEPTED, OrderStatus.REJECTED, OrderStatus.CANCELLED)
        );
        transitions.put(
                OrderStatus.ACCEPTED,
                EnumSet.of(OrderStatus.READY_FOR_PICKUP)
        );
        transitions.put(
                OrderStatus.READY_FOR_PICKUP,
                EnumSet.of(OrderStatus.PICKED_UP)
        );
        transitions.put(
                OrderStatus.PICKED_UP,
                EnumSet.of(OrderStatus.DELIVERED)
        );

        transitions.put(OrderStatus.FAILED, EnumSet.noneOf(OrderStatus.class));
        transitions.put(OrderStatus.REJECTED, EnumSet.noneOf(OrderStatus.class));
        transitions.put(OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class));
        transitions.put(OrderStatus.DELIVERED, EnumSet.noneOf(OrderStatus.class));

        ALLOWED_TRANSITIONS = Collections.unmodifiableMap(transitions);
    }

    public boolean canTransition(OrderStatus from, OrderStatus to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    public void validateTransition(OrderStatus from, OrderStatus to) {
        if (!canTransition(from, to)) {
            throw new InvalidOrderTransitionException(from, to);
        }
    }

    public Set<OrderStatus> allowedNextStates(OrderStatus from) {
        if (from == null) {
            return Set.of();
        }
        return Collections.unmodifiableSet(ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()));
    }
}
