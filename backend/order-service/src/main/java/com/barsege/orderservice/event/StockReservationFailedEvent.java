package com.barsege.orderservice.event;

public record StockReservationFailedEvent(Long orderId, String userId, String reason) {}
