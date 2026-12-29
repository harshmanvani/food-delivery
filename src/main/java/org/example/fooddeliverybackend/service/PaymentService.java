package org.example.fooddeliverybackend.service;

import lombok.RequiredArgsConstructor;
import org.example.fooddeliverybackend.dto.PayOrderRequest;
import org.example.fooddeliverybackend.dto.PayOrderResponse;
import org.example.fooddeliverybackend.dto.TrackingDtos.OrderStatusChangedEvent;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderStateMachine stateMachine;
    private final FakePaymentService fakePaymentService;
    private final ApplicationEventPublisher eventPublisher;

    public PayOrderResponse payOrder(Long customerId, Long orderId, PayOrderRequest request) {
        String key = validateAndGetKey(request);
        Order order = getCustomerOrder(customerId, orderId);

        // Double click / retry: return already-saved payment instead of charging again
        Payment existing = paymentRepository.findByIdempotencyKey(key).orElse(null);
        if (existing != null) {
            if (!existing.getOrder().getId().equals(orderId)) {
                throw new ConflictException("idempotencyKey already used for another order");
            }
            return buildResponse(order, existing, "Payment already processed");
        }

        if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
            throw new ConflictException("Order cannot be paid in status: " + order.getStatus());
        }

        Payment     payment = paymentRepository.save(Payment.builder()
                .order(order)
                .idempotencyKey(key)
                .amount(order.getTotalAmount())
                .status(PaymentStatus.PENDING)
                .build());

        FakePaymentService.PaymentResult result = fakePaymentService.charge(request.getSimulate());

        // Reload fresh in case the order was cancelled while waiting (LATE mode)
        order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));

        return applyResult(order, payment, result);
    }

    private PayOrderResponse applyResult(Order order, Payment payment, FakePaymentService.PaymentResult result) {
        LocalDateTime now = LocalDateTime.now();
        payment.setCompletedAt(now);

        if (!result.success()) {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setFailureReason(result.failureReason());
            paymentRepository.save(payment);
            updateOrder(order, OrderStatus.FAILED, PaymentStatus.FAILED, null);
            return buildResponse(order, payment, "Payment failed");
        }

        payment.setProviderReference(result.providerReference());

        if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
            payment.setStatus(PaymentStatus.SUCCESS);
            paymentRepository.save(payment);
            updateOrder(order, OrderStatus.PLACED, PaymentStatus.SUCCESS, now);
            return buildResponse(order, payment, "Payment succeeded, order placed");
        }

        // Late success on cancelled/failed order -> mark for refund
        payment.setStatus(PaymentStatus.REFUND_PENDING);
        paymentRepository.save(payment);
        order.setPaymentStatus(PaymentStatus.REFUND_PENDING);
        orderRepository.save(order);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(order.getId()));
        return buildResponse(order, payment, "Payment arrived late; marked for refund");
    }

    private void updateOrder(Order order, OrderStatus newStatus, PaymentStatus paymentStatus, LocalDateTime placedAt) {
        if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
            return;
        }
        stateMachine.validateTransition(order.getStatus(), newStatus);
        order.setStatus(newStatus);
        order.setPaymentStatus(paymentStatus);
        order.setPlacedAt(placedAt);
        orderRepository.save(order);
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().order(order).status(newStatus).build());
        eventPublisher.publishEvent(new OrderStatusChangedEvent(order.getId()));
    }

    private String validateAndGetKey(PayOrderRequest request) {
        if (request == null || request.getSimulate() == null || request.getIdempotencyKey() == null || request.getIdempotencyKey().isBlank()) {
            throw new BadRequestException("simulate and idempotencyKey are required");
        }
        return request.getIdempotencyKey().trim();
    }

    private Order getCustomerOrder(Long customerId, Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        if (!order.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("Order does not belong to customer " + customerId);
        }
        return order;
    }

    private PayOrderResponse buildResponse(Order order, Payment payment, String message) {
        return PayOrderResponse.builder()
                .orderId(order.getId())
                .paymentId(payment.getId())
                .status(order.getStatus())
                .paymentStatus(payment.getStatus())
                .providerReference(payment.getProviderReference())
                .message(message)
                .build();
    }
}
