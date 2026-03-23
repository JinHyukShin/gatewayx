package com.gatewayx.order.dto;

import com.gatewayx.order.entity.Order;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderResponse(Long id, String productName, Integer quantity,
                            BigDecimal price, String status, LocalDateTime createdAt) {

    public static OrderResponse from(Order order) {
        return new OrderResponse(order.getId(), order.getProductName(), order.getQuantity(),
                order.getPrice(), order.getStatus(), order.getCreatedAt());
    }
}
