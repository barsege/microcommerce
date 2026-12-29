package com.barsege.productservice.dto.response;

import java.math.BigDecimal;

public record ProductPrice(Long id, String name, BigDecimal price) {}
