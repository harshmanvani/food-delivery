package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.entity.PaymentMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class FakePaymentService {

    private final long lateDelayMs;
    private final Map<String, PaymentResult> completedResults = new ConcurrentHashMap<>();

    public FakePaymentService(@Value("${app.payment.late-delay-ms:5000}") long lateDelayMs) {
        this.lateDelayMs = lateDelayMs;
    }

    public PaymentResult charge(String idempotencyKey, BigDecimal amount, PaymentMode mode) {
        // Never charge twice if the gateway already finished this idempotencyKey
        PaymentResult existing = completedResults.get(idempotencyKey);
        if (existing != null) {
            return existing;
        }

        PaymentResult result = switch (mode) {
            case SUCCESS -> new PaymentResult(true, newReference(), null);
            case FAIL -> new PaymentResult(false, null, "Simulated payment failure");
            case LATE -> {
                sleepLate();
                yield new PaymentResult(true, newReference(), null);
            }
        };

        completedResults.putIfAbsent(idempotencyKey, result);
        return completedResults.get(idempotencyKey);
    }

    public Optional<PaymentResult> findResult(String idempotencyKey) {
        return Optional.ofNullable(completedResults.get(idempotencyKey));
    }

    private void sleepLate() {
        try {
            Thread.sleep(lateDelayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for late payment", e);
        }
    }

    private String newReference() {
        return "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    public record PaymentResult(boolean success, String providerReference, String failureReason) {
    }
}
