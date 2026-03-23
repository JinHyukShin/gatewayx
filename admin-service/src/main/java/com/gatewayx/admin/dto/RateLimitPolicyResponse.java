package com.gatewayx.admin.dto;

import com.gatewayx.admin.entity.RateLimitPolicyEntity;

import java.time.Instant;

/**
 * Rate Limit 정책 응답 DTO.
 */
public record RateLimitPolicyResponse(
        Long id,
        String name,
        String description,
        String tier,
        int replenishRate,
        int burstCapacity,
        int requestedTokens,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt
) {
    public static RateLimitPolicyResponse from(RateLimitPolicyEntity entity) {
        return new RateLimitPolicyResponse(
                entity.getId(),
                entity.getName(),
                entity.getDescription(),
                entity.getTier(),
                entity.getReplenishRate(),
                entity.getBurstCapacity(),
                entity.getRequestedTokens(),
                entity.isEnabled(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
