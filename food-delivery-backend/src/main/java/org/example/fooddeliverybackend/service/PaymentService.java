package org.example.fooddeliverybackend.service;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.PayOrderRequest;
import org.example.fooddeliverybackend.dto.PayOrderResponse;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.OrderStatusHistory;
import org.example.fooddeliverybackend.entity.Payment;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.example.fooddeliverybackend.exception.BadRequestException;
import org.example.fooddeliverybackend.exception.ConflictException;
import org.example.fooddeliverybackend.exception.ForbiddenException;
import org.example.fooddeliverybackend.exception.ResourceNotFoundException;
import org.example.fooddeliverybackend.repository.OrderRepository;
import org.example.fooddeliverybackend.repository.OrderStatusHistoryRepository;
import org.example.fooddeliverybackend.repository.PaymentRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderStateMachine stateMachine;
    private final FakePaymentService fakePaymentService;
    private final TransactionTemplate transactionTemplate;

    // Deliberately NOT @Transactional: never hold a DB transaction open while waiting for payment
    public PayOrderResponse payOrder(Long customerId, Long orderId, PayOrderRequest request) {
        if (request == null || request.getSimulate() == null) {
            throw new BadRequestException("simulate mode (SUCCESS, FAIL, or LATE) is required");
        }
        if (request.getIdempotencyKey() == null || request.getIdempotencyKey().isBlank()) {
            throw new BadRequestException("idempotencyKey is required");
        }
        String key = request.getIdempotencyKey().trim();

        // Step 1 (short TX): check rules and save payment as PENDING before calling gateway
        ReservedPayment reserved;
        try {
            reserved = transactionTemplate.execute(status -> reserveOrLoad(customerId, orderId, key));
        } catch (DataIntegrityViolationException ex) {
            // Two simultaneous double-clicks hit the unique idempotency_key at the same time
            reserved = transactionTemplate.execute(status -> loadExisting(customerId, orderId, key));
        }

        // Already finished earlier (double click / retry) -> return saved result without charging again
        if (reserved.status() != PaymentStatus.PENDING) {
            return buildResponse(reserved.orderId(), reserved.paymentId(), reserved.orderStatus(),
                    reserved.status(), reserved.providerReference(), "Payment already processed");
        }

        // Step 2 (NO DB TX open): call fake gateway, or reuse result if retrying after a crash
        FakePaymentService.PaymentResult result;
        if (!reserved.isNew()) {
            Optional<FakePaymentService.PaymentResult> recovered = fakePaymentService.findResult(key);
            if (recovered.isEmpty()) {
                throw new ConflictException("Payment is already in progress for this idempotencyKey");
            }
            result = recovered.get();
        } else {
            result = fakePaymentService.charge(key, reserved.amount(), request.getSimulate());
        }

        // Step 3 (short TX): update payment, order, and history together atomically
        return transactionTemplate.execute(status -> applyResult(reserved.paymentId(), result));
    }

    private ReservedPayment reserveOrLoad(Long customerId, Long orderId, String key) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));

        if (!order.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("Order " + orderId + " does not belong to customer " + customerId);
        }

        Optional<Payment> existing = paymentRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            Payment payment = existing.get();
            if (!payment.getOrder().getId().equals(orderId)) {
                throw new ConflictException("idempotencyKey was already used for a different order");
            }
            return toReserved(payment, order, false);
        }

        if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
            throw new ConflictException("Order cannot be paid in status: " + order.getStatus());
        }

        Payment payment = paymentRepository.saveAndFlush(Payment.builder()
                .order(order)
                .idempotencyKey(key)
                .amount(order.getTotalAmount())
                .status(PaymentStatus.PENDING)
                .build());

        return toReserved(payment, order, true);
    }

    private ReservedPayment loadExisting(Long customerId, Long orderId, String key) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (!order.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("Order " + orderId + " does not belong to customer " + customerId);
        }
        Payment payment = paymentRepository.findByIdempotencyKey(key)
                .orElseThrow(() -> new ConflictException("Could not load payment for idempotencyKey"));
        if (!payment.getOrder().getId().equals(orderId)) {
            throw new ConflictException("idempotencyKey was already used for a different order");
        }
        return toReserved(payment, order, false);
    }

    private PayOrderResponse applyResult(Long paymentId, FakePaymentService.PaymentResult result) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));
        Order order = payment.getOrder();

        if (payment.getStatus() != PaymentStatus.PENDING) {
            return buildResponse(order.getId(), payment.getId(), order.getStatus(),
                    payment.getStatus(), payment.getProviderReference(), "Payment already processed");
        }

        LocalDateTime now = LocalDateTime.now();
        payment.setCompletedAt(now);

        if (!result.success()) {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setFailureReason(result.failureReason());

            if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
                stateMachine.validateTransition(order.getStatus(), OrderStatus.FAILED);
                order.setStatus(OrderStatus.FAILED);
                order.setPaymentStatus(PaymentStatus.FAILED);
                orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                        .order(order)
                        .status(OrderStatus.FAILED)
                        .build());
            }
            return buildResponse(order.getId(), payment.getId(), order.getStatus(),
                    payment.getStatus(), null, "Payment failed");
        }

        payment.setProviderReference(result.providerReference());

        if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
            stateMachine.validateTransition(order.getStatus(), OrderStatus.PLACED);
            order.setStatus(OrderStatus.PLACED);
            order.setPaymentStatus(PaymentStatus.SUCCESS);
            order.setPlacedAt(now);
            payment.setStatus(PaymentStatus.SUCCESS);
            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .order(order)
                    .status(OrderStatus.PLACED)
                    .build());
            return buildResponse(order.getId(), payment.getId(), order.getStatus(),
                    payment.getStatus(), payment.getProviderReference(), "Payment succeeded, order placed");
        }

        // Late success on an already cancelled/failed order -> never move order back to PLACED
        payment.setStatus(PaymentStatus.REFUND_PENDING);
        order.setPaymentStatus(PaymentStatus.REFUND_PENDING);
        return buildResponse(order.getId(), payment.getId(), order.getStatus(),
                payment.getStatus(), payment.getProviderReference(),
                "Payment arrived after order became " + order.getStatus() + "; marked for refund");
    }

    private ReservedPayment toReserved(Payment payment, Order order, boolean isNew) {
        return new ReservedPayment(
                payment.getId(),
                order.getId(),
                payment.getAmount(),
                payment.getStatus(),
                order.getStatus(),
                payment.getProviderReference(),
                isNew
        );
    }

    private PayOrderResponse buildResponse(
            Long orderId,
            Long paymentId,
            OrderStatus status,
            PaymentStatus paymentStatus,
            String providerReference,
            String message
    ) {
        return PayOrderResponse.builder()
                .orderId(orderId)
                .paymentId(paymentId)
                .status(status)
                .paymentStatus(paymentStatus)
                .providerReference(providerReference)
                .message(message)
                .build();
    }

    private record ReservedPayment(
            Long paymentId,
            Long orderId,
            BigDecimal amount,
            PaymentStatus status,
            OrderStatus orderStatus,
            String providerReference,
            boolean isNew
    ) {
    }
}
