package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.dto.TrackingDtos.LocationUpdateEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.StatusUpdateEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingEndedEvent;
import org.example.fooddeliverybackend.dto.TrackingDtos.TrackingSnapshotResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

@Component
public class OrderTrackingHub {

    public static final String EVENT_SNAPSHOT = "snapshot";
    public static final String EVENT_LOCATION = "location";
    public static final String EVENT_STATUS = "status";
    public static final String EVENT_TRACKING_ENDED = "tracking_ended";

    private final ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> emittersByOrderId = new ConcurrentHashMap<>();
    private final long sseTimeoutMs;
    private final Supplier<SseEmitter> emitterFactory;

    @Autowired
    public OrderTrackingHub(
            @Value("${app.tracking.sse-timeout-ms:1800000}") long sseTimeoutMs
    ) {
        this(sseTimeoutMs, () -> new SseEmitter(sseTimeoutMs));
    }

    OrderTrackingHub(long sseTimeoutMs, Supplier<SseEmitter> emitterFactory) {
        this.sseTimeoutMs = sseTimeoutMs;
        this.emitterFactory = emitterFactory;
    }

    public SseEmitter subscribe(Long orderId, TrackingSnapshotResponse initialSnapshot) {
        SseEmitter emitter = emitterFactory.get();

        if (initialSnapshot.terminal()) {
            sendSafely(orderId, emitter, SseEmitter.event()
                    .name(EVENT_TRACKING_ENDED)
                    .data(new TrackingEndedEvent(
                            initialSnapshot.orderId(),
                            initialSnapshot.status(),
                            initialSnapshot.etaMinutes(),
                            endedMessage(initialSnapshot.status())
                    )));
            emitter.complete();
            return emitter;
        }

        CopyOnWriteArrayList<SseEmitter> list = emittersByOrderId
                .computeIfAbsent(orderId, id -> new CopyOnWriteArrayList<>());
        list.add(emitter);

        Runnable cleanup = () -> removeEmitter(orderId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        boolean sent = sendSafely(orderId, emitter, SseEmitter.event()
                .name(EVENT_SNAPSHOT)
                .data(initialSnapshot));
        if (!sent) {
            removeEmitter(orderId, emitter);
        }

        return emitter;
    }

    public void sendLocation(Long orderId, LocationUpdateEvent event) {
        broadcast(orderId, SseEmitter.event().name(EVENT_LOCATION).data(event));
    }

    public void sendStatus(Long orderId, StatusUpdateEvent event) {
        broadcast(orderId, SseEmitter.event().name(EVENT_STATUS).data(event));
    }

    public void completeOrder(Long orderId, TrackingEndedEvent event) {
        List<SseEmitter> emitters = emittersByOrderId.remove(orderId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }

        for (SseEmitter emitter : emitters) {
            sendSafely(orderId, emitter, SseEmitter.event().name(EVENT_TRACKING_ENDED).data(event));
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // Emitter may already be closed by the client
            }
        }
    }

    @Scheduled(fixedRateString = "${app.tracking.heartbeat-ms:15000}")
    public void sendHeartbeats() {
        for (Long orderId : List.copyOf(emittersByOrderId.keySet())) {
            broadcast(orderId, SseEmitter.event().comment("keep-alive"));
        }
    }

    public int subscriberCount(Long orderId) {
        List<SseEmitter> list = emittersByOrderId.get(orderId);
        return list == null ? 0 : list.size();
    }

    public long getSseTimeoutMs() {
        return sseTimeoutMs;
    }

    public static String endedMessage(org.example.fooddeliverybackend.entity.OrderStatus status) {
        return "Order " + status.name().toLowerCase() + ". Tracking stopped.";
    }

    private void broadcast(Long orderId, SseEmitter.SseEventBuilder eventBuilder) {
        List<SseEmitter> emitters = emittersByOrderId.get(orderId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }

        for (SseEmitter emitter : emitters) {
            if (!sendSafely(orderId, emitter, eventBuilder)) {
                removeEmitter(orderId, emitter);
            }
        }
    }

    private boolean sendSafely(Long orderId, SseEmitter emitter, SseEmitter.SseEventBuilder eventBuilder) {
        try {
            emitter.send(eventBuilder);
            return true;
        } catch (IOException | IllegalStateException ex) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // Ignore secondary close error
            }
            return false;
        }
    }

    private void removeEmitter(Long orderId, SseEmitter emitter) {
        emittersByOrderId.computeIfPresent(orderId, (id, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}
