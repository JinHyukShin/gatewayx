package com.gatewayx.user.dto;

import com.gatewayx.user.entity.ApiKey;

import java.time.Instant;

public record ApiKeyResponse(
        Long id,
        String name,
        String keyPrefix,
        String apiKey,
        String rateLimitTier,
        boolean enabled,
        Instant createdAt
) {
    /** 목록 조회용: apiKey(원본) 미포함 */
    public static ApiKeyResponse from(ApiKey entity) {
        return new ApiKeyResponse(
                entity.getId(),
                entity.getName(),
                entity.getKeyPrefix(),
                null,
                entity.getRateLimitTier().name(),
                entity.isEnabled(),
                entity.getCreatedAt()
        );
    }

    /** 생성 직후용: 원본 apiKey 1회 노출 */
    public static ApiKeyResponse withRawKey(ApiKey entity, String rawKey) {
        return new ApiKeyResponse(
                entity.getId(),
                entity.getName(),
                entity.getKeyPrefix(),
                rawKey,
                entity.getRateLimitTier().name(),
                entity.isEnabled(),
                entity.getCreatedAt()
        );
    }
}
