package com.barsege.paymentservice.service;

import com.barsege.paymentservice.dto.PaymentResult;
import com.barsege.paymentservice.entity.Payment;
import com.barsege.paymentservice.entity.PaymentStatus;
import com.barsege.paymentservice.event.PaymentCompletedEvent;
import com.barsege.paymentservice.event.PaymentFailedEvent;
import com.barsege.paymentservice.event.StockReservedEvent;
import com.barsege.paymentservice.messaging.PaymentEventPublisher;
import com.barsege.paymentservice.provider.PaymentProvider;
import com.barsege.paymentservice.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import static org.mockito.Mockito.doThrow;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private PaymentRepository paymentRepository;
    private PaymentEventPublisher paymentEventPublisher;
    private PaymentProvider paymentProvider;
    private PaymentService paymentService;
    private Payment payment;

    @BeforeEach
    void setUp() {
        paymentRepository = mock(PaymentRepository.class);
        paymentEventPublisher = mock(PaymentEventPublisher.class);
        paymentProvider = mock(PaymentProvider.class);
        paymentService = new PaymentService(paymentRepository,
                new PaymentNotification(paymentRepository, paymentEventPublisher), paymentProvider);
        payment = Payment.builder().orderId(10L).userId("user-1").amount(BigDecimal.valueOf(100))
                .status(PaymentStatus.PENDING).build();
        when(paymentRepository.claim(10L, "user-1", BigDecimal.valueOf(100), "TRY", "FAKE")).thenReturn(1, 0);
        when(paymentRepository.findByOrderId(10L)).thenReturn(Optional.of(payment));
        when(paymentRepository.findForUpdateByOrderId(10L)).thenReturn(Optional.of(payment));
        ReflectionTestUtils.setField(paymentService, "paymentMethod", "MOCK");
        when(paymentProvider.providerType()).thenReturn(com.barsege.paymentservice.entity.PaymentProvider.FAKE);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void shouldPublishCompletedEventWhenProviderSucceeds() {
        when(paymentProvider.pay(any())).thenReturn(new PaymentResult(true, "tx-1", null));

        paymentService.processPayment(stockReservedEvent());
        paymentService.processPayment(stockReservedEvent());
        verify(paymentProvider).pay(any());

        verify(paymentRepository, times(1)).save(any(Payment.class));
        verify(paymentEventPublisher).publishPaymentCompleted(any(PaymentCompletedEvent.class));
        verify(paymentEventPublisher, never()).publishPaymentFailed(any(PaymentFailedEvent.class));
    }

    @Test
    void shouldPublishFailedEventWhenProviderFails() {
        when(paymentProvider.pay(any())).thenReturn(new PaymentResult(false, null, "declined"));

        paymentService.processPayment(stockReservedEvent());
        paymentService.processPayment(stockReservedEvent());
        verify(paymentProvider).pay(any());

        ArgumentCaptor<PaymentFailedEvent> eventCaptor = ArgumentCaptor.forClass(PaymentFailedEvent.class);
        verify(paymentRepository, times(1)).save(any(Payment.class));
        verify(paymentEventPublisher).publishPaymentFailed(eventCaptor.capture());
        verify(paymentEventPublisher, never()).publishPaymentCompleted(any(PaymentCompletedEvent.class));
        assertThat(eventCaptor.getValue().reason()).isEqualTo("declined");
    }
    
    @Test
    void shouldMarkPaymentUnknownWhenProviderThrowsException() {
        when(paymentProvider.pay(any()))
                .thenThrow(new RuntimeException("provider unavailable"));

        paymentService.processPayment(stockReservedEvent());
        paymentService.processPayment(stockReservedEvent());
        verify(paymentProvider).pay(any());

        ArgumentCaptor<Payment> paymentCaptor =
                ArgumentCaptor.forClass(Payment.class);

        verify(paymentRepository, times(1))
                .save(paymentCaptor.capture());

        Payment savedPayment = paymentCaptor.getValue();

        assertThat(savedPayment.getStatus())
                .isEqualTo(PaymentStatus.UNKNOWN);

        assertThat(savedPayment.getFailureReason())
                .contains("doğrulanamadı");

        assertThat(savedPayment.getCompletedAt())
                .isNull();

        verify(paymentEventPublisher, never())
                .publishPaymentFailed(any(PaymentFailedEvent.class));

        verify(paymentEventPublisher, never())
                .publishPaymentCompleted(any(PaymentCompletedEvent.class));
    }

    @Test
    void shouldNotChargeWhileFirstAttemptIsPending() {
        when(paymentRepository.claim(10L, "user-1", BigDecimal.valueOf(100), "TRY", "FAKE")).thenReturn(0);
        paymentService.processPayment(stockReservedEvent());
        verify(paymentProvider, never()).pay(any());
        verify(paymentEventPublisher, never()).publishPaymentCompleted(any());
    }

    @Test
    void shouldOnlyRetryNotificationAfterPublishFailure() {
        when(paymentProvider.pay(any())).thenReturn(new PaymentResult(true, "tx-1", null));
        doThrow(new IllegalStateException("broker unavailable")).doNothing()
                .when(paymentEventPublisher).publishPaymentCompleted(any());
        assertThatThrownBy(() -> paymentService.processPayment(stockReservedEvent()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(payment.getNotificationPending()).isTrue();

        paymentService.processPayment(stockReservedEvent());
        paymentService.processPayment(stockReservedEvent());
        verify(paymentProvider).pay(any());
        verify(paymentEventPublisher, times(2)).publishPaymentCompleted(any());
        assertThat(payment.getNotificationPending()).isFalse();
    }

    private StockReservedEvent stockReservedEvent() {
        return new StockReservedEvent(
                10L,
                "user-1",
                BigDecimal.valueOf(100),
                "TRY",
                List.of()
        );
    }
}
