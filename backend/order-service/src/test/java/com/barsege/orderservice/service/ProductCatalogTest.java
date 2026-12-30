package com.barsege.orderservice.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductCatalogTest {
    @Test
    void shouldReadCatalogPriceAndRejectUnavailableCatalog() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/products/prices", exchange -> {
            try (exchange) {
                String ids = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (!exchange.getRequestMethod().equals("POST") || !ids.equals("[7]")) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                byte[] body = """
                        [{"id":7,"name":"Çanta","price":123.45}]
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            var catalog = new ProductCatalog(RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort());
            var product = catalog.prices(Set.of(7L)).get(7L);
            assertThat(product.name()).isEqualTo("Çanta");
            assertThat(product.price()).isEqualByComparingTo("123.45");
            assertThatThrownBy(() -> catalog.prices(Set.of(8L))).isInstanceOf(ProductCatalog.Unavailable.class);
        } finally {
            server.stop(0);
        }
    }
}
