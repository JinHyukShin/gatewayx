package com.gatewayx.product.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public record ProductRequest(
        @NotBlank(message = "상품명은 필수입니다")
        String name,

        String description,

        @NotNull(message = "가격은 필수입니다")
        @PositiveOrZero(message = "가격은 0 이상이어야 합니다")
        BigDecimal price,

        @NotNull(message = "재고는 필수입니다")
        @PositiveOrZero(message = "재고는 0 이상이어야 합니다")
        Integer stock
) {
}
