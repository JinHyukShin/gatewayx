package com.gatewayx.admin.dto;

import com.gatewayx.admin.entity.CircuitBreakerConfigEntity;

import java.time.Instant;

/**
 * Circuit Breaker 설정 응답 DTO.
 */
public record CircuitBreakerConfigResponse(
        Long id,
        String name,
        double failureRateThreshold,
        double slowCallRateThreshold,
        long slowCallDurationMs,
        int slidingWindowSize,
        int minimumNumberOfCalls,
        long waitDurationInOpenMs,
        int permittedCallsInHalfOpen,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt
) {
    public static CircuitBreakerConfigResponse from(CircuitBreakerConfigEntity entity) {
        return new CircuitBreakerConfigResponse(
                entity.getId(),
                entity.getName(),
                entity.getFailureRateThreshold(),
                entity.getSlowCallRateThreshold(),
                entity.getSlowCallDurationMs(),
                entity.getSlidingWindowSize(),
                entity.getMinimumNumberOfCalls(),
                entity.getWaitDurationInOpenMs(),
                entity.getPermittedCallsInHalfOpen(),
                entity.isEnabled(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
