package com.barsege.orderservice.dto.request;

import jakarta.validation.Valid;
import com.barsege.orderservice.entity.DeliveryAddress;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record CreateOrderRequest(
        String userId,
        @NotEmpty @Valid List<@NotNull CreateOrderItemRequest> items,
        @NotNull @Valid DeliveryAddress delivery
) {
}
