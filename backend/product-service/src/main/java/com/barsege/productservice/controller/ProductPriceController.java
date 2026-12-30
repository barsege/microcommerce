package com.barsege.productservice.controller;

import com.barsege.productservice.dto.response.ProductPrice;
import com.barsege.productservice.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
public class ProductPriceController {
    private final ProductRepository products;

    @PostMapping("/internal/products/prices")
    public List<ProductPrice> prices(@RequestBody Set<Long> ids) {
        return products.findByIdInAndActiveTrue(ids);
    }
}
