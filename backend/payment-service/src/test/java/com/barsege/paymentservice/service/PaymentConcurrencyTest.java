package com.barsege.paymentservice.service;

import com.barsege.paymentservice.dto.PaymentResult;
import com.barsege.paymentservice.entity.PaymentStatus;
import com.barsege.paymentservice.event.PaymentItemEvent;
import com.barsege.paymentservice.event.StockReservedEvent;
import com.barsege.paymentservice.messaging.PaymentEventPublisher;
import com.barsege.paymentservice.provider.PaymentProvider;
import com.barsege.paymentservice.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.*;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@EnabledIfEnvironmentVariable(named = "PAYMENT_TEST_URL", matches = "jdbc:postgresql:.*")
@DataJpaTest(properties = {
        "spring.datasource.url=${PAYMENT_TEST_URL}",
        "spring.datasource.username=${PAYMENT_TEST_USER}",
        "spring.datasource.password=${PAYMENT_TEST_PASSWORD}",
        "spring.jpa.hibernate.ddl-auto=update"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PaymentService.class, PaymentNotification.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PaymentConcurrencyTest {
    @Autowired PaymentService service;
    @Autowired PaymentRepository payments;
    @MockitoBean PaymentProvider provider;
    @MockitoBean PaymentEventPublisher publisher;

    @Test
    void concurrentDeliveriesShouldOnlyChargeOnce() throws Exception {
        when(provider.providerType()).thenReturn(com.barsege.paymentservice.entity.PaymentProvider.FAKE);
        when(provider.pay(any())).thenReturn(new PaymentResult(true, "tx-1", null));
        long orderId = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        var event = new StockReservedEvent(orderId, "test-user", BigDecimal.TEN, "TRY",
                List.of(new PaymentItemEvent(12L, 2, 11L)));
        var start = new CyclicBarrier(8);
        var pool = Executors.newFixedThreadPool(8);
        try {
            var tasks = IntStream.range(0, 8).mapToObj(i -> pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                service.processPayment(event);
                return true;
            })).toList();
            for (var task : tasks) task.get(30, TimeUnit.SECONDS);
            service.processPayment(event);
            verify(provider).pay(any());
            verify(publisher).publishPaymentCompleted(argThat(e -> e.items().equals(event.items())));
            var payment = payments.findByOrderId(orderId).orElseThrow();
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
            assertThat(payment.getNotificationPending()).isFalse();
        } finally {
            pool.shutdownNow();
        }
    }
}
