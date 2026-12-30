package com.barsege.orderservice.messaging;

import com.barsege.orderservice.config.RabbitMQConfig;
import com.barsege.orderservice.entity.OrderStatus;
import com.barsege.orderservice.event.StockReservationFailedEvent;
import com.barsege.orderservice.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class StockEventListener {
    private final OrderRepository orders;

    @Transactional
    @RabbitListener(queues = RabbitMQConfig.STOCK_FAILED_QUEUE)
    public void handleStockFailure(StockReservationFailedEvent event) {
        var order = orders.findForUpdateById(event.orderId())
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + event.orderId()));
        if (order.getStatus() == OrderStatus.CREATED && order.getUserId().equals(event.userId())) {
            order.setStatus(OrderStatus.STOCK_RESERVATION_FAILED);
            order.setStockFailureReason(event.reason());
        }
    }
}
