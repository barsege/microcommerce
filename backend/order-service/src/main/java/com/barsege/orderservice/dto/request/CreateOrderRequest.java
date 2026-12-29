package com.barsege.orderservice.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record CreateOrderRequest(
        String userId,
        @NotEmpty @Valid List<@NotNull CreateOrderItemRequest> items
) {
}
