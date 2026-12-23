package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.entity.PaymentMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class FakePaymentService {

    private final long lateDelayMs;

    public FakePaymentService(@Value("${app.payment.late-delay-ms:5000}") long lateDelayMs) {
        this.lateDelayMs = lateDelayMs;
    }

    public PaymentResult charge(PaymentMode mode) {
        return switch (mode) {
            case SUCCESS -> new PaymentResult(true, newReference(), null);
            case FAIL -> new PaymentResult(false, null, "Simulated payment failure");
            case LATE -> {
                sleepLate();
                yield new PaymentResult(true, newReference(), null);
            }
        };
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
