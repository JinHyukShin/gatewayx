package com.gatewayx.product.dto;

import com.gatewayx.product.entity.Product;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ProductResponse(Long id, String name, String description,
                              BigDecimal price, Integer stock, LocalDateTime createdAt) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(product.getId(), product.getName(), product.getDescription(),
                product.getPrice(), product.getStock(), product.getCreatedAt());
    }
}
