package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.dto.TrackingDtos.DeliveryInfo;
import org.example.fooddeliverybackend.dto.TrackingDtos.LocationUpdateEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.RestaurantInfo;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingEndedEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingSnapshotResponse;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class OrderTrackingHubTest {

    private TrackingSnapshotResponse snapshot(Long orderId, OrderStatus status, boolean terminal) {
        return new TrackingSnapshotResponse(
                orderId,
                status,
                PaymentStatus.SUCCESS,
                terminal,
                new RestaurantInfo(1L, "Spice Garden", new BigDecimal("12.9716"), new BigDecimal("77.5946")),
                new DeliveryInfo("MG Road", new BigDecimal("12.9756"), new BigDecimal("77.6066")),
                null,
                terminal ? 0 : 8,
                LocalDateTime.now()
        );
    }

    @Test
    void keepsSubscriptionsIsolatedByOrderId() throws IOException {
        SseEmitter emitterOrder1 = mock(SseEmitter.class);
        SseEmitter emitterOrder2 = mock(SseEmitter.class);
        Deque<SseEmitter> queue = new ArrayDeque<>();
        queue.add(emitterOrder1);
        queue.add(emitterOrder2);

        OrderTrackingHub hub = new OrderTrackingHub(60_000L, queue::removeFirst);

        hub.subscribe(1L, snapshot(1L, OrderStatus.PICKED_UP, false));
        hub.subscribe(2L, snapshot(2L, OrderStatus.PICKED_UP, false));

        assertEquals(1, hub.subscriberCount(1L));
        assertEquals(1, hub.subscriberCount(2L));

        hub.sendLocation(1L, new LocationUpdateEvent(
                1L, 4L, new BigDecimal("12.9730"), new BigDecimal("77.5990"), LocalDateTime.now(), 5
        ));

        // emitterOrder1 gets snapshot + location (2 sends); emitterOrder2 gets only its snapshot (1 send)
        verify(emitterOrder1, times(2)).send(any(SseEmitter.SseEventBuilder.class));
        verify(emitterOrder2, times(1)).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    void doesNotRegisterTerminalOrderAndCompletesImmediately() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        OrderTrackingHub hub = new OrderTrackingHub(60_000L, () -> emitter);

        hub.subscribe(10L, snapshot(10L, OrderStatus.DELIVERED, true));

        assertEquals(0, hub.subscriberCount(10L));
        verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
        verify(emitter, times(1)).complete();
    }

    @Test
    void completeOrderRemovesSubscribersAndStopsFuturePushes() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        OrderTrackingHub hub = new OrderTrackingHub(60_000L, () -> emitter);

        hub.subscribe(5L, snapshot(5L, OrderStatus.PICKED_UP, false));
        assertEquals(1, hub.subscriberCount(5L));

        hub.completeOrder(5L, new TrackingEndedEvent(5L, OrderStatus.DELIVERED, 0, "Delivered"));

        assertEquals(0, hub.subscriberCount(5L));
        verify(emitter, times(2)).send(any(SseEmitter.SseEventBuilder.class)); // snapshot + tracking_ended
        verify(emitter, times(1)).complete();

        hub.sendLocation(5L, new LocationUpdateEvent(
                5L, 4L, new BigDecimal("12.9756"), new BigDecimal("77.6066"), LocalDateTime.now(), 0
        ));
        // Still only 2 sends — nothing delivered after completion
        verify(emitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    void removesDeadEmitterWhenBroadcastFails() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        OrderTrackingHub hub = new OrderTrackingHub(60_000L, () -> emitter);

        hub.subscribe(7L, snapshot(7L, OrderStatus.PICKED_UP, false));
        assertEquals(1, hub.subscriberCount(7L));

        doThrow(new IOException("Client disconnected"))
                .when(emitter).send(any(SseEmitter.SseEventBuilder.class));

        hub.sendLocation(7L, new LocationUpdateEvent(
                7L, 4L, new BigDecimal("12.9730"), new BigDecimal("77.5990"), LocalDateTime.now(), 5
        ));

        assertEquals(0, hub.subscriberCount(7L));
        verify(emitter).complete();
    }
}
