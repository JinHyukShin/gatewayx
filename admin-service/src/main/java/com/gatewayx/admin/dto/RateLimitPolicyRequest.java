package com.gatewayx.admin.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Rate Limit 정책 생성/수정 요청 DTO.
 */
public record RateLimitPolicyRequest(
        @NotBlank(message = "name is required")
        String name,

        String description,

        @NotBlank(message = "tier is required")
        @Pattern(regexp = "FREE|STANDARD|PREMIUM|CUSTOM", message = "tier must be FREE, STANDARD, PREMIUM, or CUSTOM")
        String tier,

        @Min(value = 1, message = "replenishRate must be > 0")
        int replenishRate,

        @Min(value = 1, message = "burstCapacity must be > 0")
        int burstCapacity,

        @Min(value = 1, message = "requestedTokens must be > 0")
        int requestedTokens,

        boolean enabled
) {
}
