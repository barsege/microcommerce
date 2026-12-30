package com.barsege.paymentservice.repository;

import com.barsege.paymentservice.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    // Commit ownership before contacting the provider, even if the caller later fails.
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO payments (order_id, user_id, amount, currency, provider, status, created_at)
            VALUES (:orderId, :userId, :amount, :currency, :provider, 'PENDING', CURRENT_TIMESTAMP)
            ON CONFLICT (order_id) DO NOTHING
            """, nativeQuery = true)
    int claim(Long orderId, String userId, BigDecimal amount, String currency, String provider);

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    default void prepareCheckout(Long orderId, String userId, BigDecimal amount, String currency,
                                 java.util.List<com.barsege.paymentservice.event.PaymentItemEvent> items) {
        if (claim(orderId, userId, amount, currency, "IYZICO") == 1) {
            var payment = findByOrderId(orderId).orElseThrow();
            payment.setNotificationItems(items);
            payment.setCheckoutExpiresAt(java.time.LocalDateTime.now().plusMinutes(15));
        }
    }

    Optional<Payment> findByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Payment> findForUpdateByCheckoutToken(String token);

    @Query("select p.orderId from Payment p where p.notificationPending = true or p.checkoutExpiresAt < CURRENT_TIMESTAMP")
    java.util.List<Long> findOutstandingOrders();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Payment> findForUpdateByOrderId(Long orderId);
}
