package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.exception.GlobalExceptionHandler;
import org.example.fooddeliverybackend.exception.InvalidOrderTransitionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderStateMachineTest {

    private final OrderStateMachine stateMachine = new OrderStateMachine();

    @ParameterizedTest
    @CsvSource({
            "PAYMENT_PENDING, PLACED",
            "PAYMENT_PENDING, FAILED",
            "PAYMENT_PENDING, CANCELLED",
            "PLACED, ACCEPTED",
            "PLACED, REJECTED",
            "PLACED, CANCELLED",
            "ACCEPTED, READY_FOR_PICKUP",
            "READY_FOR_PICKUP, PICKED_UP",
            "PICKED_UP, DELIVERED"
    })
    void allowsEveryValidTransition(OrderStatus from, OrderStatus to) {
        assertTrue(stateMachine.canTransition(from, to));
        assertDoesNotThrow(() -> stateMachine.validateTransition(from, to));
    }

    @ParameterizedTest
    @CsvSource({
            "PAYMENT_PENDING, ACCEPTED",
            "PAYMENT_PENDING, DELIVERED",
            "PLACED, READY_FOR_PICKUP",
            "PLACED, DELIVERED",
            "ACCEPTED, PICKED_UP",
            "ACCEPTED, DELIVERED",
            "READY_FOR_PICKUP, DELIVERED",
            "PLACED, PAYMENT_PENDING",
            "ACCEPTED, PLACED",
            "READY_FOR_PICKUP, ACCEPTED",
            "PICKED_UP, READY_FOR_PICKUP",
            "DELIVERED, PICKED_UP",
            "ACCEPTED, CANCELLED",
            "ACCEPTED, REJECTED",
            "READY_FOR_PICKUP, CANCELLED",
            "PICKED_UP, CANCELLED",
            "DELIVERED, CANCELLED",
            "FAILED, PLACED",
            "FAILED, CANCELLED",
            "REJECTED, ACCEPTED",
            "CANCELLED, PLACED",
            "CANCELLED, ACCEPTED",
            "DELIVERED, PLACED",
            "PAYMENT_PENDING, PAYMENT_PENDING",
            "PLACED, PLACED",
            "ACCEPTED, ACCEPTED",
            "DELIVERED, DELIVERED"
    })
    void refusesInvalidTransitions(OrderStatus from, OrderStatus to) {
        assertFalse(stateMachine.canTransition(from, to));

        InvalidOrderTransitionException ex = assertThrows(
                InvalidOrderTransitionException.class,
                () -> stateMachine.validateTransition(from, to)
        );
        assertEquals(from, ex.getFrom());
        assertEquals(to, ex.getTo());
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"FAILED", "REJECTED", "CANCELLED", "DELIVERED"})
    void terminalStatesHaveNoNextStates(OrderStatus terminalStatus) {
        assertTrue(stateMachine.allowedNextStates(terminalStatus).isEmpty());
    }

    @Test
    void refusesNullStates() {
        assertFalse(stateMachine.canTransition(null, OrderStatus.PLACED));
        assertFalse(stateMachine.canTransition(OrderStatus.PLACED, null));
        assertFalse(stateMachine.canTransition(null, null));
        assertTrue(stateMachine.allowedNextStates(null).isEmpty());
    }

    @Test
    void invalidTransitionReturns409Conflict() {
        ResponseStatus responseStatus = InvalidOrderTransitionException.class.getAnnotation(ResponseStatus.class);
        assertNotNull(responseStatus);
        assertEquals(HttpStatus.CONFLICT, responseStatus.value());

        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        InvalidOrderTransitionException ex =
                new InvalidOrderTransitionException(OrderStatus.ACCEPTED, OrderStatus.CANCELLED);

        ResponseEntity<Map<String, Object>> response = handler.handleConflict(ex);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(409, response.getBody().get("status"));
    }
}
