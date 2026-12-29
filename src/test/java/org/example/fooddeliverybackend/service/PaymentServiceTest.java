package org.example.fooddeliverybackend.service;

import org.example.fooddeliverybackend.dto.PayOrderRequest;
import org.example.fooddeliverybackend.dto.PayOrderResponse;
import org.example.fooddeliverybackend.dto.TrackingDtos.OrderStatusChangedEvent;
import org.example.fooddeliverybackend.entity.Customer;
import org.example.fooddeliverybackend.entity.Order;
import org.example.fooddeliverybackend.entity.OrderStatus;
import org.example.fooddeliverybackend.entity.OrderStatusHistory;
import org.example.fooddeliverybackend.entity.Payment;
import org.example.fooddeliverybackend.entity.PaymentMode;
import org.example.fooddeliverybackend.entity.PaymentStatus;
import org.example.fooddeliverybackend.repository.OrderRepository;
import org.example.fooddeliverybackend.repository.OrderStatusHistoryRepository;
import org.example.fooddeliverybackend.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionOperations;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;

    @Mock
    private FakePaymentService fakePaymentService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(
                orderRepository,
                paymentRepository,
                orderStatusHistoryRepository,
                new OrderStateMachine(),
                fakePaymentService,
                eventPublisher,
                TransactionOperations.withoutTransaction()
        );
    }

    private Order sampleOrder(OrderStatus status, PaymentStatus paymentStatus) {
        return Order.builder()
                .id(10L)
                .customer(Customer.builder().id(1L).name("Aarav").build())
                .status(status)
                .paymentStatus(paymentStatus)
                .totalAmount(new BigDecimal("350.00"))
                .build();
    }

    @Test
    void lateDuplicateSuccessDoesNotOverwritePaidOrderStatus() {
        Order pendingOrder = sampleOrder(OrderStatus.PAYMENT_PENDING, PaymentStatus.PENDING);
        Order alreadyPlacedOrder = sampleOrder(OrderStatus.PLACED, PaymentStatus.SUCCESS);
        PayOrderRequest request = new PayOrderRequest(PaymentMode.LATE, "key-late-1");

        when(paymentRepository.findByIdempotencyKey("key-late-1")).thenReturn(Optional.empty());
        when(orderRepository.findById(10L)).thenReturn(Optional.of(pendingOrder));
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(alreadyPlacedOrder));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(fakePaymentService.charge(PaymentMode.LATE))
                .thenReturn(new FakePaymentService.PaymentResult(true, "PAY-DUP1", null));

        PayOrderResponse response = paymentService.payOrder(1L, 10L, request);

        assertEquals(OrderStatus.PLACED, alreadyPlacedOrder.getStatus());
        assertEquals(PaymentStatus.SUCCESS, alreadyPlacedOrder.getPaymentStatus());
        assertEquals(PaymentStatus.REFUND_PENDING, response.getPaymentStatus());
        assertEquals("Order already paid; duplicate payment marked for refund", response.getMessage());
        verify(orderRepository, never()).save(alreadyPlacedOrder);
        verify(eventPublisher, never()).publishEvent(any(OrderStatusChangedEvent.class));
    }

    @Test
    void lateSuccessOnCancelledOrderMarksOrderAndPaymentForRefund() {
        Order pendingOrder = sampleOrder(OrderStatus.PAYMENT_PENDING, PaymentStatus.PENDING);
        Order cancelledOrder = sampleOrder(OrderStatus.CANCELLED, PaymentStatus.PENDING);
        PayOrderRequest request = new PayOrderRequest(PaymentMode.LATE, "key-late-2");

        when(paymentRepository.findByIdempotencyKey("key-late-2")).thenReturn(Optional.empty());
        when(orderRepository.findById(10L)).thenReturn(Optional.of(pendingOrder));
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(cancelledOrder));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(fakePaymentService.charge(PaymentMode.LATE))
                .thenReturn(new FakePaymentService.PaymentResult(true, "PAY-LATE2", null));

        PayOrderResponse response = paymentService.payOrder(1L, 10L, request);

        assertEquals(OrderStatus.CANCELLED, cancelledOrder.getStatus());
        assertEquals(PaymentStatus.REFUND_PENDING, cancelledOrder.getPaymentStatus());
        assertEquals(PaymentStatus.REFUND_PENDING, response.getPaymentStatus());
        assertEquals("Payment arrived late; marked for refund", response.getMessage());
        verify(orderRepository).save(cancelledOrder);
        verify(eventPublisher).publishEvent(new OrderStatusChangedEvent(10L));
    }

    @Test
    void normalPaymentSuccessPlacesOrderAndPublishesEvent() {
        Order pendingOrder = sampleOrder(OrderStatus.PAYMENT_PENDING, PaymentStatus.PENDING);
        PayOrderRequest request = new PayOrderRequest(PaymentMode.SUCCESS, "key-ok-1");

        when(paymentRepository.findByIdempotencyKey("key-ok-1")).thenReturn(Optional.empty());
        when(orderRepository.findById(10L)).thenReturn(Optional.of(pendingOrder));
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(pendingOrder));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(fakePaymentService.charge(PaymentMode.SUCCESS))
                .thenReturn(new FakePaymentService.PaymentResult(true, "PAY-OK1", null));

        PayOrderResponse response = paymentService.payOrder(1L, 10L, request);

        assertEquals(OrderStatus.PLACED, pendingOrder.getStatus());
        assertEquals(PaymentStatus.SUCCESS, pendingOrder.getPaymentStatus());
        assertEquals(PaymentStatus.SUCCESS, response.getPaymentStatus());
        verify(orderStatusHistoryRepository).save(any(OrderStatusHistory.class));
        verify(eventPublisher).publishEvent(new OrderStatusChangedEvent(10L));
    }
}
