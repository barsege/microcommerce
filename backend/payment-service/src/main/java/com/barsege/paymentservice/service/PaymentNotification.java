package com.barsege.paymentservice.service;

import com.barsege.paymentservice.entity.PaymentStatus;
import com.barsege.paymentservice.event.PaymentCompletedEvent;
import com.barsege.paymentservice.event.PaymentFailedEvent;
import com.barsege.paymentservice.messaging.PaymentEventPublisher;
import com.barsege.paymentservice.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PaymentNotification {
    private final PaymentRepository payments;
    private final PaymentEventPublisher publisher;

    // A redelivery after a broker error can retry only the saved notification.
    @Transactional
    public void sendPending(Long orderId) {
        var payment = payments.findForUpdateByOrderId(orderId).orElseThrow();
        if (!Boolean.TRUE.equals(payment.getNotificationPending())) {
            return;
        }
        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            publisher.publishPaymentCompleted(new PaymentCompletedEvent(orderId, payment.getUserId(),
                    payment.getAmount(), payment.getNotificationItems()));
        } else if (payment.getStatus() == PaymentStatus.FAILED) {
            publisher.publishPaymentFailed(new PaymentFailedEvent(orderId, payment.getUserId(),
                    payment.getFailureReason(), payment.getNotificationItems()));
        } else {
            return;
        }
        payment.setNotificationPending(false);
        payment.setNotificationItems(null);
    }
}
