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
import com.barsege.paymentservice.provider.IyzicoPaymentProvider;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.client.RestClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    @Autowired PlatformTransactionManager manager;

    @Test
    void hostedCheckoutKeepsOneSessionAndConfirmsOnlyOnce() throws Exception {
        long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        var items = List.of(new PaymentItemEvent(12L, 2, 11L));
        payments.prepareCheckout(id, "owner", BigDecimal.TEN, "TRY", items);
        payments.prepareCheckout(id, "owner", BigDecimal.TEN, "TRY", items);
        var gateway = mock(IyzicoPaymentProvider.class);
        when(gateway.configured()).thenReturn(true);
        String token = "test-" + id;
        when(gateway.initialize(any(), any(), any(), any(), any())).thenReturn(
                new IyzicoPaymentProvider.Session(token, "https://sandbox-cpp.iyzipay.com", 600));
        when(gateway.retrieve(any())).thenReturn(new IyzicoPaymentProvider.Result(
                IyzicoPaymentProvider.Outcome.PAID, "transaction"));
        var orders = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        orders.createContext("/api/orders/", exchange -> {
            try (exchange) {
                String json = exchange.getRequestURI().getPath().endsWith("/delivery")
                        ? "{\"city\":\"Ankara\"}" : "{\"items\":[],\"orderId\":123}";
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        orders.start();
        try {
            var tx = new TransactionTemplate(manager);
            var checkout = new CheckoutService(payments, gateway, RestClient.builder(),
                    "http://127.0.0.1:" + orders.getAddress().getPort());
            Jwt owner = Jwt.withTokenValue("local").header("alg", "test").subject("owner").build();
            Jwt stranger = Jwt.withTokenValue("other").header("alg", "test").subject("other").build();
            assertThatThrownBy(() -> tx.execute(t -> checkout.start(id, stranger, null, "127.0.0.1")))
                    .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
            for (int i = 0; i < 2; i++) {
                var page = tx.execute(t -> checkout.start(id, owner, "11111111111", "127.0.0.1"));
                assertThat(page.state()).isEqualTo("READY");
            }
            verify(gateway, times(1)).initialize(any(), any(), any(), any(), any());
            tx.execute(t -> checkout.callback(token));
            tx.execute(t -> checkout.callback(token));
            verify(gateway, times(1)).retrieve(any());
            var saved = payments.findByOrderId(id).orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
            assertThat(saved.getNotificationItems()).isEqualTo(items);
            assertThat(saved.getNotificationPending()).isTrue();
        } finally {
            orders.stop(0);
        }
    }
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
