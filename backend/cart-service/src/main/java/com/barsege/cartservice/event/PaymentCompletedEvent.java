package com.barsege.cartservice.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentCompletedEvent(Long orderId, String userId, List<Item> items) {
    public record Item(Long productId, Integer quantity, Long cartItemId) {}
}
