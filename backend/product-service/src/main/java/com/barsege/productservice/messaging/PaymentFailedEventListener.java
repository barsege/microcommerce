package com.barsege.productservice.messaging;

import com.barsege.productservice.config.RabbitMQConfig;
import com.barsege.productservice.event.PaymentFailedEvent;
import com.barsege.productservice.service.ProductService;
import com.barsege.productservice.event.StockItemEvent;
import java.util.Comparator;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PaymentFailedEventListener {

    private final ProductService productService;

    @org.springframework.transaction.annotation.Transactional
    @RabbitListener(queues = RabbitMQConfig.PAYMENT_FAILED_QUEUE)
    public void handlePaymentFailed(PaymentFailedEvent event) {

        event.items().stream().sorted(Comparator.comparing(StockItemEvent::productId)).forEach(item ->
                productService.releaseStock(item.productId(), item.quantity())
        );
    }
}
