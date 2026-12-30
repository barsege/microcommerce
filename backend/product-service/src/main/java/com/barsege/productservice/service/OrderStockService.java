package com.barsege.productservice.service;

import com.barsege.productservice.entity.OrderStock.Status;
import com.barsege.productservice.event.OrderCreatedEvent;
import com.barsege.productservice.event.PaymentCompletedEvent;
import com.barsege.productservice.event.PaymentFailedEvent;
import com.barsege.productservice.event.PaymentItemEvent;
import com.barsege.productservice.event.StockItemEvent;
import com.barsege.productservice.event.StockReservationFailedEvent;
import com.barsege.productservice.event.StockReservedEvent;
import com.barsege.productservice.messaging.StockEventPublisher;
import com.barsege.productservice.repository.OrderStockRepository;
import java.util.Comparator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderStockService {
    private final OrderStockRepository orders;
    private final ProductService products;
    private final StockEventPublisher publisher;

    @Transactional
    public void reserve(OrderCreatedEvent event) {
        var items = event.items().stream()
                .map(item -> new StockItemEvent(item.productId(), item.quantity(), item.cartItemId()))
                .toList();
        boolean firstDelivery = orders.insertIfAbsent(event.orderId(), Status.RESERVED.name()) == 1;
        var stock = orders.findForUpdateByOrderId(event.orderId()).orElseThrow();
        if (firstDelivery) {
            products.reserveStock(items).ifPresent(stock::reject);
        }

        // A retry can deliver the saved reservation result again if the original reply was lost.
        if (stock.getStatus() == Status.REJECTED) {
            publisher.publishStockReservationFailed(
                    new StockReservationFailedEvent(event.orderId(), event.userId(), stock.getFailureReason()));
        } else if (stock.getStatus() == Status.RESERVED) {
            publisher.publishStockReserved(new StockReservedEvent(
                    event.orderId(), event.userId(), event.totalAmount(), event.currencyCode(), items));
        }
    }

    @Transactional
    public void confirm(PaymentCompletedEvent event) {
        if (!settle(event.orderId(), Status.CONFIRMED)) return;

        event.items().stream().sorted(Comparator.comparing(PaymentItemEvent::productId))
                .forEach(item -> products.confirmStock(item.productId(), item.quantity()));
    }

    @Transactional
    public void release(PaymentFailedEvent event) {
        if (!settle(event.orderId(), Status.RELEASED)) return;

        event.items().stream().sorted(Comparator.comparing(StockItemEvent::productId))
                .forEach(item -> products.releaseStock(item.productId(), item.quantity()));
    }

    private boolean settle(Long orderId, Status result) {
        // Orders that were already awaiting payment during deployment have no reservation row yet.
        if (orders.insertIfAbsent(orderId, result.name()) == 1) return true;

        var stock = orders.findForUpdateByOrderId(orderId).orElseThrow();
        if (stock.getStatus() != Status.RESERVED) return false;

        stock.settle(result);
        return true;
    }
}
