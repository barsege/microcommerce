package com.barsege.productservice.repository;

import com.barsege.productservice.entity.OrderStock;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface OrderStockRepository extends Repository<OrderStock, Long> {
    @Modifying
    @Query(value = """
            INSERT INTO order_stock (order_id, status) VALUES (:orderId, :status)
            ON CONFLICT (order_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(Long orderId, String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OrderStock> findForUpdateByOrderId(Long orderId);
}
