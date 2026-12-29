package com.barsege.productservice.messaging;

import com.barsege.productservice.config.RabbitMQConfig;
import com.barsege.productservice.event.PaymentCompletedEvent;
import com.barsege.productservice.service.ProductService;
import com.barsege.productservice.event.PaymentItemEvent;
import java.util.Comparator;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PaymentCompletedEventListener {

    private final ProductService productService;

    @org.springframework.transaction.annotation.Transactional
    @RabbitListener(queues = RabbitMQConfig.PAYMENT_COMPLETED_QUEUE)
    public void handlePaymentCompleted(PaymentCompletedEvent event) {

        event.items().stream().sorted(Comparator.comparing(PaymentItemEvent::productId)).forEach(item ->
                productService.confirmStock(item.productId(), item.quantity())
        );
    }
}
