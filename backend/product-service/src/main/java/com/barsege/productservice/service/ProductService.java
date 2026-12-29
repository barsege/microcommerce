package com.barsege.productservice.service;

import com.barsege.productservice.dto.request.CreateProductRequest;
import com.barsege.productservice.dto.request.UpdateProductRequest;
import com.barsege.productservice.dto.response.ProductResponse;
import com.barsege.productservice.entity.Product;
import com.barsege.productservice.event.StockItemEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import com.barsege.productservice.mapper.ProductMapper;
import com.barsege.productservice.repository.ProductRepository;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    public Page<ProductResponse> getProducts(Pageable pageable) {
        return productRepository.findByActiveTrue(pageable)
                .map(ProductMapper::toResponse);
    }

    public ProductResponse getProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + id));

        return ProductMapper.toResponse(product);
    }

    public ProductResponse createProduct(CreateProductRequest request) {
        Product product = Product.builder()
                .name(request.name())
                .description(request.description())
                .price(request.price())
                .stock(request.stock())
                .reservedStock(0)
                .category(request.category())
                .imageUrl(request.imageUrl())
                .active(true)
                .build();

        Product savedProduct = productRepository.save(product);

        return ProductMapper.toResponse(savedProduct);
    }

    @Transactional
    public ProductResponse updateProduct(Long id, UpdateProductRequest request) {
        if (request.price() == null && request.stock() == null) {
            throw new IllegalArgumentException("Fiyat veya stok girin.");
        }

        Product product = productRepository.findForUpdateById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + id));

        if (request.stock() != null) {
            if (request.expectedStock() == null) {
                throw new IllegalArgumentException("Güncellemeden önce görülen stok değeri gerekli.");
            }
            if (!request.expectedStock().equals(product.getStock())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Stok değişti. Listeyi yenileyip tekrar deneyin.");
            }
            if (request.stock() < product.getReservedStock()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Toplam stok ayrılmış " + product.getReservedStock() + " adedin altına inemez.");
            }
            product.setStock(request.stock());
        }
        if (request.price() != null) {
            product.setPrice(request.price());
        }

        return ProductMapper.toResponse(product);
    }

    @Transactional
    public Optional<String> reserveStock(List<StockItemEvent> items) {
        // Lock products in a consistent order, including when carts list them in reverse.
        Map<Long, Long> quantities = new TreeMap<>();
        for (var item : items) {
            if (item.quantity() <= 0) {
                return Optional.of("Ürün adedi geçersiz.");
            }
            quantities.merge(item.productId(), item.quantity().longValue(), Long::sum);
        }

        Map<Long, Product> products = new HashMap<>();
        for (var entry : quantities.entrySet()) {
            Product product = productRepository.findForUpdateById(entry.getKey()).orElse(null);
            if (product == null || !Boolean.TRUE.equals(product.getActive())) {
                return Optional.of("Ürün artık satışta değil (ürün no " + entry.getKey() + ").");
            }
            int available = product.getStock() - product.getReservedStock();
            if (available < entry.getValue()) {
                return Optional.of(product.getName() + " için stok yetersiz. İstenen adet "
                        + entry.getValue() + ", mevcut adet " + available + ".");
            }
            products.put(entry.getKey(), product);
        }

        // JPA persists changes only after the entire cart has passed validation.
        quantities.forEach((id, quantity) -> {
            Product product = products.get(id);
            product.setReservedStock(product.getReservedStock() + quantity.intValue());
        });
        return Optional.empty();
    }

    @Transactional
    public void releaseStock(Long productId, Integer quantity) {
        Product product = productRepository.findForUpdateById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + productId));

        int newReservedStock = product.getReservedStock() - quantity;

        if (newReservedStock < 0) {
            newReservedStock = 0;
        }

        product.setReservedStock(newReservedStock);
        productRepository.save(product);
    }

    @Transactional
    public void confirmStock(Long productId, Integer quantity) {
        Product product = productRepository.findForUpdateById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + productId));

        int newStock = product.getStock() - quantity;
        int newReservedStock = product.getReservedStock() - quantity;

        if (newStock < 0) {
            throw new IllegalArgumentException("Stock cannot be negative for product: " + productId);
        }

        if (newReservedStock < 0) {
            newReservedStock = 0;
        }

        product.setStock(newStock);
        product.setReservedStock(newReservedStock);

        productRepository.save(product);
    }
}
