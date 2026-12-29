package com.barsege.productservice.service;

import com.barsege.productservice.dto.request.CreateProductRequest;
import com.barsege.productservice.dto.request.UpdateProductRequest;
import com.barsege.productservice.dto.response.ProductResponse;
import com.barsege.productservice.entity.Product;
import com.barsege.productservice.repository.ProductRepository;
import com.barsege.productservice.event.StockItemEvent;
import com.barsege.productservice.event.OrderCreatedEvent;
import com.barsege.productservice.event.OrderCreatedItemEvent;
import com.barsege.productservice.messaging.OrderCreatedEventListener;
import com.barsege.productservice.messaging.StockEventPublisher;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.argThat;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    void shouldListActiveProductsWithPagination() {
        PageRequest pageable = PageRequest.of(0, 10);
        when(productRepository.findByActiveTrue(pageable))
                .thenReturn(new PageImpl<>(List.of(product()), pageable, 1));

        Page<ProductResponse> result = productService.getProducts(pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).name()).isEqualTo("Keyboard");
        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    void shouldReturnProductById() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product()));

        ProductResponse response = productService.getProductById(1L);

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.availableStock()).isEqualTo(8);
    }

    @Test
    void shouldThrowWhenProductNotFound() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProductById(99L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Product not found");
    }

    @Test
    void shouldCreateProduct() {
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> {
            Product saved = invocation.getArgument(0);
            saved.setId(2L);
            return saved;
        });

        ProductResponse response = productService.createProduct(new CreateProductRequest(
                "Mouse",
                "Wireless mouse",
                BigDecimal.valueOf(25),
                5,
                "Accessories",
                "image"
        ));

        assertThat(response.id()).isEqualTo(2L);
        assertThat(response.availableStock()).isEqualTo(5);
        verify(productRepository).save(any(Product.class));
    }

    @Test
    void shouldReserveAllProducts() {
        Product first = product();
        Product second = product();
        second.setId(2L);
        when(productRepository.findForUpdateById(1L)).thenReturn(Optional.of(first));
        when(productRepository.findForUpdateById(2L)).thenReturn(Optional.of(second));

        assertThat(productService.reserveStock(List.of(
                new StockItemEvent(2L, 8, 11L), new StockItemEvent(1L, 3, 11L)))).isEmpty();
        assertThat(first.getReservedStock()).isEqualTo(5);
        assertThat(second.getReservedStock()).isEqualTo(10);
    }

    @Test
    void shouldUpdatePriceAndStockWhileKeepingReservations() {
        Product product = product();
        when(productRepository.findForUpdateById(1L)).thenReturn(Optional.of(product));

        ProductResponse updated = productService.updateProduct(1L,
                new UpdateProductRequest(BigDecimal.valueOf(125), 7, 10));

        assertThat(updated.price()).isEqualByComparingTo("125");
        assertThat(updated.stock()).isEqualTo(7);
        assertThat(updated.reservedStock()).isEqualTo(2);
        assertThat(updated.availableStock()).isEqualTo(5);
    }

    @Test
    void shouldRejectStockBelowReservationsOrBasedOnAnOldQuantity() {
        Product product = product();
        when(productRepository.findForUpdateById(1L)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> productService.updateProduct(1L,
                new UpdateProductRequest(BigDecimal.ONE, 1, 10))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> productService.updateProduct(1L,
                new UpdateProductRequest(null, 8, 11))).isInstanceOf(ResponseStatusException.class);
        assertThat(product.getStock()).isEqualTo(10);
        assertThat(product.getReservedStock()).isEqualTo(2);
        assertThat(product.getPrice()).isEqualByComparingTo("100");
    }

    @Test
    void shouldRejectCombinedQuantityAcrossLines() {
        Product product = product();
        when(productRepository.findForUpdateById(1L)).thenReturn(Optional.of(product));
        assertThat(productService.reserveStock(List.of(
                new StockItemEvent(1L, 5, 11L), new StockItemEvent(1L, 4, 11L)))).isPresent();
        assertThat(product.getReservedStock()).isEqualTo(2);
    }

    @Test
    void shouldKeepExistingReservationsAndSkipPaymentWhenSecondProductIsShort() {
        Product first = product();
        Product second = product();
        second.setId(2L);
        second.setName("Kitap");
        second.setStock(2);
        when(productRepository.findForUpdateById(1L)).thenReturn(Optional.of(first));
        when(productRepository.findForUpdateById(2L)).thenReturn(Optional.of(second));
        var publisher = mock(StockEventPublisher.class);
        var listener = new OrderCreatedEventListener(productService, publisher);
        listener.handleOrderCreated(new OrderCreatedEvent(42L, "user", BigDecimal.TEN, "TRY", List.of(
                new OrderCreatedItemEvent(1L, "Keyboard", BigDecimal.ONE, 2, 11L),
                new OrderCreatedItemEvent(2L, "Kitap", BigDecimal.ONE, 8, 11L))));

        assertThat(first.getReservedStock()).isEqualTo(2);
        assertThat(second.getReservedStock()).isEqualTo(2);
        verify(publisher, never()).publishStockReserved(any());
        verify(publisher).publishStockReservationFailed(argThat(event ->
                event.orderId().equals(42L) && event.reason().contains("Kitap")));
    }

    @Test
    void shouldLeaveFirstProductUntouchedWhenSecondIsMissing() {
        Product first = product();
        when(productRepository.findForUpdateById(1L)).thenReturn(Optional.of(first));
        when(productRepository.findForUpdateById(2L)).thenReturn(Optional.empty());
        assertThat(productService.reserveStock(List.of(
                new StockItemEvent(1L, 1, 11L), new StockItemEvent(2L, 1, 11L)))).isPresent();
        assertThat(first.getReservedStock()).isEqualTo(2);
    }

    @Test
    void shouldReleaseStock() {
        Product product = product();
        when(productRepository.findForUpdateById(1L)).thenReturn(Optional.of(product));

        productService.releaseStock(1L, 1);

        assertThat(product.getReservedStock()).isEqualTo(1);
        verify(productRepository).save(product);
    }

    @Test
    void shouldConfirmStock() {
        Product product = product();
        when(productRepository.findForUpdateById(1L)).thenReturn(Optional.of(product));

        productService.confirmStock(1L, 2);

        assertThat(product.getStock()).isEqualTo(8);
        assertThat(product.getReservedStock()).isZero();
        verify(productRepository).save(product);
    }

    private Product product() {
        return Product.builder()
                .id(1L)
                .name("Keyboard")
                .description("Mechanical")
                .price(BigDecimal.valueOf(100))
                .stock(10)
                .reservedStock(2)
                .category("Accessories")
                .imageUrl("image")
                .active(true)
                .build();
    }
}
