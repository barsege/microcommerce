package com.barsege.productservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

@Getter
@Entity
@Table(name = "order_stock")
public class OrderStock {
    public enum Status { RESERVED, REJECTED, CONFIRMED, RELEASED }

    @Id
    @Column(name = "order_id")
    private Long orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(length = 1024)
    private String failureReason;

    protected OrderStock() {}

    public void reject(String reason) {
        status = Status.REJECTED;
        failureReason = reason;
    }

    public void settle(Status result) {
        status = result;
    }
}
