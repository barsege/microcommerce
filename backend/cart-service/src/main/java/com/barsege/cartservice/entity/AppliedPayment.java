package com.barsege.cartservice.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "cart_applied_payments")
public class AppliedPayment {
    @Id
    private Long orderId;
    private String userId;
}
