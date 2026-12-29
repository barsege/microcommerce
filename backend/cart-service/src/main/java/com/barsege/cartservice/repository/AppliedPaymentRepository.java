package com.barsege.cartservice.repository;

import com.barsege.cartservice.entity.AppliedPayment;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface AppliedPaymentRepository extends Repository<AppliedPayment, Long> {
    @Modifying
    @Query(value = """
            INSERT INTO cart_applied_payments (order_id, user_id) VALUES (:orderId, :userId)
            ON CONFLICT (order_id) DO NOTHING
            """, nativeQuery = true)
    int markApplied(Long orderId, String userId);

    boolean existsByOrderIdAndUserId(Long orderId, String userId);
}
