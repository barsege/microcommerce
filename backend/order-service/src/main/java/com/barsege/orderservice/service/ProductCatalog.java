package com.barsege.orderservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Component
public class ProductCatalog {
    public record ProductPrice(Long id, String name, BigDecimal price) {}

    public static class Unavailable extends RuntimeException {
        public Unavailable(Throwable cause) {
            super("Ürün fiyatları doğrulanamadı. Lütfen tekrar deneyin.", cause);
        }
    }

    private final RestClient client;

    public ProductCatalog(RestClient.Builder builder, @Value("${product-service.url}") String url) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        client = builder.baseUrl(url).requestFactory(factory).build();
    }

    public Map<Long, ProductPrice> prices(Set<Long> ids) {
        ProductPrice[] response;
        try {
            response = client.post().uri("/internal/products/prices").body(ids)
                    .retrieve().body(ProductPrice[].class);
        } catch (RestClientException ex) {
            throw new Unavailable(ex);
        }
        if (response == null) throw new Unavailable(null);

        Map<Long, ProductPrice> result = new HashMap<>();
        for (ProductPrice product : response) {
            if (product == null || product.id() == null || product.name() == null
                    || product.price() == null || product.price().signum() <= 0
                    || result.put(product.id(), product) != null) {
                throw new Unavailable(null);
            }
        }
        return result;
    }
}
