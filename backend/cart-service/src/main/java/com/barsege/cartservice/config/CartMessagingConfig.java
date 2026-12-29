package com.barsege.cartservice.config;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CartMessagingConfig {
    public static final String PAID_QUEUE = "cart.payment-completed.queue";

    @Bean
    Declarables cartPaymentBindings() {
        var exchange = new TopicExchange("payment.exchange");
        var queue = new Queue(PAID_QUEUE);
        return new Declarables(exchange, queue, BindingBuilder.bind(queue).to(exchange).with("payment.completed"));
    }

    @Bean
    Jackson2JsonMessageConverter cartMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
