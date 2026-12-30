package com.barsege.paymentservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Currency;
import java.util.List;
import com.barsege.paymentservice.event.PaymentItemEvent;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long orderId;

    @Column(unique = true)
    private String checkoutToken;

    @Column(length = 2048)
    private String checkoutUrl;

    private LocalDateTime checkoutExpiresAt;

    // Null on legacy records, whose notifications must not be replayed.
    private Boolean notificationPending;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<PaymentItemEvent> notificationItems;

    private String userId;

    private BigDecimal amount;
    
    @Column(nullable = false, length = 3)
    private Currency currency;
    
    private String providerTransactionId;

    @Enumerated(EnumType.STRING)
    private PaymentStatus status;

    @Enumerated(EnumType.STRING)
    private PaymentProvider provider;

    private String failureReason;

    private LocalDateTime createdAt;
    
    private LocalDateTime completedAt;

    @PrePersist
    void prePersist() {
        this.createdAt = LocalDateTime.now();
    }
}
