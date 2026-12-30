package com.barsege.productservice.service;

import com.barsege.productservice.dto.request.CreateProductRequest;
import com.barsege.productservice.dto.request.UpdateProductRequest;
import com.barsege.productservice.event.OrderCreatedEvent;
import com.barsege.productservice.event.OrderCreatedItemEvent;
import com.barsege.productservice.event.PaymentCompletedEvent;
import com.barsege.productservice.event.PaymentFailedEvent;
import com.barsege.productservice.event.PaymentItemEvent;
import com.barsege.productservice.event.StockItemEvent;
import com.barsege.productservice.event.StockReservationFailedEvent;
import com.barsege.productservice.messaging.OrderStockListener;
import com.barsege.productservice.messaging.StockEventPublisher;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@EnabledIfEnvironmentVariable(named = "PRODUCT_TEST_URL", matches = "jdbc:postgresql:.*")
@DataJpaTest(properties = {
        "spring.datasource.url=${PRODUCT_TEST_URL}",
        "spring.datasource.username=${PRODUCT_TEST_USER}",
        "spring.datasource.password=${PRODUCT_TEST_PASSWORD}",
        "spring.jpa.hibernate.ddl-auto=update"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ProductService.class, OrderStockService.class, OrderStockListener.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OrderStockConcurrencyTest {
    @Autowired ProductService products;
    @Autowired OrderStockListener listener;
    @MockitoBean StockEventPublisher publisher;

    @Test
    void reservesAndConfirmsOnceAcrossConcurrentDeliveries() throws Exception {
        long product = createProduct(10);
        long order = orderId();
        var created = created(order, product, 2);
        sendConcurrently(() -> listener.handleOrderCreated(created));
        assertStock(product, 10, 2);
        verify(publisher, times(8)).publishStockReserved(any());

        listener.handleOrderCreated(created(orderId(), product, 3));
        var paid = paid(order, product, 2);
        sendConcurrently(() -> listener.handlePaymentCompleted(paid));
        listener.handleOrderCreated(created);
        listener.handlePaymentFailed(failed(order, product, 2));

        assertStock(product, 8, 3);
        verify(publisher, times(9)).publishStockReserved(any());
    }

    @Test
    void releasesOnlyTheFailedOrdersReservation() throws Exception {
        long product = createProduct(10);
        long failedOrder = orderId();
        listener.handleOrderCreated(created(failedOrder, product, 2));
        listener.handleOrderCreated(created(orderId(), product, 3));
        sendConcurrently(() -> listener.handlePaymentFailed(failed(failedOrder, product, 2)));
        listener.handlePaymentCompleted(paid(failedOrder, product, 2));

        assertStock(product, 10, 3);
    }

    @Test
    void repeatsTheOriginalRejectionAfterRestocking() {
        long product = createProduct(1);
        long order = orderId();
        var created = created(order, product, 2);
        listener.handleOrderCreated(created);
        products.updateProduct(product, new UpdateProductRequest(null, 10, 1));
        listener.handleOrderCreated(created);

        assertStock(product, 10, 0);
        var result = ArgumentCaptor.forClass(StockReservationFailedEvent.class);
        verify(publisher, times(2)).publishStockReservationFailed(result.capture());
        assertThat(result.getAllValues().get(1)).isEqualTo(result.getAllValues().get(0));
        verify(publisher, never()).publishStockReserved(any());
    }

    @Test
    void rollsBackStockAndSettlementWhenAProductUpdateFails() {
        long product = createProduct(10);
        long order = orderId();
        listener.handleOrderCreated(created(order, product, 2));
        var invalid = new PaymentCompletedEvent(order, "test", BigDecimal.TEN,
                List.of(new PaymentItemEvent(product, 2), new PaymentItemEvent(Long.MAX_VALUE, 1)));
        assertThatThrownBy(() -> listener.handlePaymentCompleted(invalid)).isInstanceOf(IllegalArgumentException.class);
        assertStock(product, 10, 2);

        listener.handlePaymentCompleted(paid(order, product, 2));
        assertStock(product, 8, 0);
    }

    @Test
    void settlesAnOrderReservedBeforeTheUpgradeOnce() {
        long product = createProduct(10);
        var priorItems = List.of(new StockItemEvent(product, 2, null));
        assertThat(products.reserveStock(priorItems)).isEmpty();
        long order = orderId();
        listener.handlePaymentCompleted(paid(order, product, 2));
        listener.handlePaymentCompleted(paid(order, product, 2));
        listener.handleOrderCreated(created(order, product, 2));

        assertStock(product, 8, 0);
    }

    private long createProduct(int stock) {
        return products.createProduct(new CreateProductRequest("Test", null, BigDecimal.TEN, stock, null, null)).id();
    }

    private static long orderId() {
        return ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    }

    private static OrderCreatedEvent created(long orderId, long productId, int quantity) {
        return new OrderCreatedEvent(orderId, "test", BigDecimal.TEN, "TRY",
                List.of(new OrderCreatedItemEvent(productId, "Test", BigDecimal.TEN, quantity, null)));
    }

    private static PaymentCompletedEvent paid(long orderId, long productId, int quantity) {
        return new PaymentCompletedEvent(orderId, "test", BigDecimal.TEN,
                List.of(new PaymentItemEvent(productId, quantity)));
    }

    private static PaymentFailedEvent failed(long orderId, long productId, int quantity) {
        return new PaymentFailedEvent(orderId, "test", "cancelled", List.of(new StockItemEvent(productId, quantity, null)));
    }

    private void assertStock(long id, int total, int reserved) {
        var product = products.getProductById(id);
        assertThat(product.stock()).isEqualTo(total);
        assertThat(product.reservedStock()).isEqualTo(reserved);
    }

    private static void sendConcurrently(Runnable event) throws Exception {
        int workers = 8;
        var ready = new CyclicBarrier(workers);
        var executor = Executors.newFixedThreadPool(workers);
        try {
            List<Future<Void>> attempts = IntStream.range(0, workers).mapToObj(i -> executor.submit(() -> {
                ready.await(10, TimeUnit.SECONDS);
                event.run();
                return (Void) null;
            })).toList();
            for (var attempt : attempts) {
                attempt.get(25, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
