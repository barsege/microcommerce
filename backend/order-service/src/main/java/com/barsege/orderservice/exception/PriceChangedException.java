package com.barsege.orderservice.exception;

import com.barsege.orderservice.dto.response.OrderItemResponse;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.List;

@Getter
public class PriceChangedException extends RuntimeException {
    private final BigDecimal totalAmount;
    private final List<OrderItemResponse> items;

    public PriceChangedException(BigDecimal totalAmount, List<OrderItemResponse> items) {
        super("Sepetteki fiyatlar değişti. Yeni toplamı kontrol edip onaylayın.");
        this.totalAmount = totalAmount;
        this.items = items;
    }
}
