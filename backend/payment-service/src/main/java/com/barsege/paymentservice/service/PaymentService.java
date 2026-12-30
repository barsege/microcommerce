package com.barsege.paymentservice.service;

import com.barsege.paymentservice.dto.PaymentRequest;
import com.barsege.paymentservice.dto.PaymentResult;
import com.barsege.paymentservice.entity.Payment;
import com.barsege.paymentservice.entity.PaymentStatus;
import com.barsege.paymentservice.event.StockReservedEvent;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.barsege.paymentservice.provider.PaymentProvider;
import com.barsege.paymentservice.repository.PaymentRepository;
import org.springframework.lang.Nullable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;


@Service
@Slf4j
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentNotification notification;
    private final PaymentProvider paymentProvider;

    public PaymentService(PaymentRepository paymentRepository, PaymentNotification notification,
                          @Nullable PaymentProvider paymentProvider) {
        this.paymentRepository = paymentRepository;
        this.notification = notification;
        this.paymentProvider = paymentProvider;
    }

    @Value("${payment.payment-method:MOCK}")
    private String paymentMethod;

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void processPayment(StockReservedEvent event) {
        // Only the explicit mock profile has an immediate payment provider.
        if (paymentProvider == null) {
            paymentRepository.prepareCheckout(event.orderId(), event.userId(), event.totalAmount(),
                    event.currencyCode(), event.items());
            notification.sendPending(event.orderId());
            return;
        }
        int inserted = paymentRepository.claim(event.orderId(), event.userId(), event.totalAmount(),
                event.currencyCode(), paymentProvider.providerType().name());
        if (inserted == 0) {
            notification.sendPending(event.orderId());
            return;
        }

        Payment payment = paymentRepository.findByOrderId(event.orderId()).orElseThrow();
        PaymentRequest request = new PaymentRequest(
                event.orderId(),
                event.userId(),
                event.totalAmount(),
                event.currencyCode(),
                paymentMethod,
                null,
                null,
                null,
                null,
                null
        );

        PaymentResult result;
        try {
            result = paymentProvider.pay(request);
        } catch (Exception exception) {
            log.error("Payment needs reconciliation. orderId={}, error={}",
                    event.orderId(), exception.getClass().getSimpleName());
            payment.setStatus(PaymentStatus.UNKNOWN);
            payment.setFailureReason("Ödeme sonucu doğrulanamadı. Sağlayıcı kaydını kontrol edin.");
            paymentRepository.save(payment);
            return;
        }

        payment.setStatus(result.success() ? PaymentStatus.SUCCESS : PaymentStatus.FAILED);
        payment.setProviderTransactionId(result.transactionId());
        payment.setCompletedAt(LocalDateTime.now());
        String reason = result.failureReason();
        if (reason != null) {
            payment.setFailureReason(reason.substring(0, Math.min(reason.length(), 255)));
        }
        payment.setNotificationItems(event.items());
        payment.setNotificationPending(true);
        paymentRepository.save(payment);
        notification.sendPending(event.orderId());
    }
}
