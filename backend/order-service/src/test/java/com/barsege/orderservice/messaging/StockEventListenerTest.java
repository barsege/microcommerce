package com.barsege.orderservice.messaging;

import com.barsege.orderservice.entity.Order;
import com.barsege.orderservice.entity.OrderStatus;
import com.barsege.orderservice.event.StockReservationFailedEvent;
import com.barsege.orderservice.mapper.OrderMapper;
import com.barsege.orderservice.repository.OrderRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StockEventListenerTest {
    private final OrderRepository orders = mock(OrderRepository.class);
    private final StockEventListener listener = new StockEventListener(orders);
    private final StockReservationFailedEvent event =
            new StockReservationFailedEvent(42L, "user", "Kitap için stok yetersiz.");

    @Test
    void shouldExposeFailureReasonAndIgnoreRepeatedFailure() {
        var order = Order.builder().userId("user").status(OrderStatus.CREATED).build();
        when(orders.findForUpdateById(42L)).thenReturn(Optional.of(order));
        listener.handleStockFailure(event);
        listener.handleStockFailure(new StockReservationFailedEvent(42L, "user", "Diğer hata"));
        var response = OrderMapper.toResponse(order);
        assertThat(response.status()).isEqualTo(OrderStatus.STOCK_RESERVATION_FAILED);
        assertThat(response.stockFailureReason()).isEqualTo(event.reason());
    }

    @Test
    void shouldIgnoreLateFailureForPaidOrder() {
        var order = Order.builder().userId("user").status(OrderStatus.PAID).build();
        when(orders.findForUpdateById(42L)).thenReturn(Optional.of(order));
        listener.handleStockFailure(event);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getStockFailureReason()).isNull();
    }
}
